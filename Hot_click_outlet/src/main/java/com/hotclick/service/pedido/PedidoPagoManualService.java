package com.hotclick.service.pedido;

import com.hotclick.model.ComprobanteSinpe;
import com.hotclick.service.payment.PaymentOrderConfirmationService;
import com.hotclick.model.OrigenPedido;
import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import com.hotclick.repository.ComprobanteSinpeRepository;
import com.hotclick.repository.PagoRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.exception.ContraEntregaSoloPlataformaException;
import com.hotclick.service.AggregatorService;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.PaymentService;
import com.hotclick.service.payment.PedidoGrupoService;
import com.hotclick.utils.Constants;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * SEC-05: confirmación manual del pago ({@code → PAGADO}) desde el cambio de estado.
 *
 * <ul>
 *   <li>Solo para métodos manuales (efectivo / contra entrega, SINPE, transferencia). Un pedido de
 *       tarjeta (STRIPE, ONVO) o con un {@link Pago} de pasarela nunca se marca a mano.</li>
 *   <li>Exige una referencia del pago (máx. {@value #LARGO_MAXIMO_REFERENCIA} caracteres) o, en SINPE,
 *       un comprobante subido por el cliente que queda aprobado por quien confirma.</li>
 *   <li>Sin {@link Pago} (venta manual o de tienda) se registra uno {@value Constants#PROVEEDOR_MANUAL}
 *       CAPTURADO con el mismo monto del pedido: es la marca que mira el despacho (SEC-09).</li>
 *   <li>Si hay un {@link Pago} SINPE pendiente, se captura y se confirma por el mismo camino que la
 *       aprobación de comprobantes ({@link PaymentService#confirmarPedido}): todo el grupo pasa a PAGADO,
 *       se consumen las reservas y la billetera se acredita después del commit.</li>
 *   <li>Un pago que cubre pedidos de otros negocios solo lo confirma un ADMIN.</li>
 *   <li>Efectivo con retiro en tienda: {@code PENDIENTE_COMPROBANTE → ENTREGADO} registra el cobro
 *       ({@link #confirmarCobroAlRetirar}).</li>
 *   <li>Siempre queda auditado (EMPRENDEDOR o ADMIN): usuario, empresa, pedido, estado anterior y
 *       nuevo, método y referencia.</li>
 * </ul>
 */
@Service
public class PedidoPagoManualService {

    public static final int LARGO_MAXIMO_REFERENCIA = 100;
    public static final String ACCION_AUDITORIA = "PEDIDO_PAGO_MANUAL";

    /**
     * Métodos que se cobran en mano y por eso se pueden confirmar a mano. SINPE y transferencia NO están:
     * SINPE solo existe dentro de la pasarela ONVO y un cobro electrónico nunca se confirma con una
     * referencia de texto (G1: un vendedor podía comprarse a sí mismo y acreditarse saldo).
     */
    static final Set<String> METODOS_MANUALES = Set.of("EFECTIVO", "CONTRA_ENTREGA");

    /** Único método que se cobra al retirar: con retiro en tienda pasa a ENTREGADO sin PAGADO previo. */
    static final Set<String> METODOS_COBRO_AL_RETIRAR = Set.of("EFECTIVO");
    static final String METODO_EFECTIVO = "EFECTIVO";

    /** Estados de una venta manual ya pagada que todavía se puede despachar. */
    static final Set<String> ESTADOS_PAGADOS_DESPACHABLES = Set.of(
        Constants.PEDIDO_PAGADO, Constants.PEDIDO_CONFIRMADO, Constants.PEDIDO_PREPARANDO,
        Constants.PEDIDO_EN_PREPARACION, Constants.PEDIDO_LISTO_RETIRO);

    public static final String MENSAJE_METODO_NO_MANUAL =
        "Este pedido no se puede marcar como pagado a mano: solo los pagos en efectivo. "
            + "Los pagos electrónicos (tarjeta, SINPE, transferencia) los confirma la pasarela.";
    public static final String MENSAJE_PAGO_PASARELA =
        "Este pedido se paga con %s: el pago lo confirma la pasarela y no se puede marcar como pagado a mano.";
    public static final String MENSAJE_REFERENCIA_REQUERIDA =
        "Para marcar el pedido como pagado indicá la referencia del pago "
            + "(quién recibió el efectivo).";
    public static final String MENSAJE_REFERENCIA_LARGA =
        "La referencia del pago no puede superar " + LARGO_MAXIMO_REFERENCIA + " caracteres.";
    public static final String MENSAJE_GRUPO_OTROS_NEGOCIOS =
        "Este pago incluye pedidos de otros negocios; solo HotClick puede confirmarlo.";
    static final String MENSAJE_SOLO_CONTRA_ENTREGA_NORMAL = "Solo aplica a contra entrega con Envío Normal.";
    public static final String MENSAJE_PAGO_CERRADO = "El pago ya fue %s y no se puede confirmar.";

    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    @Autowired private PedidoGrupoService pedidoGrupoService;
    @Autowired private PagoRepository pagoRepository;
    @Autowired private ComprobanteSinpeRepository comprobanteRepository;
    @Autowired @Lazy private PaymentService paymentService;
    @Autowired private AuditoriaAdminRegistroService auditoria;
    @Autowired private CompanyScope companyScope;
    @Autowired private AutocompraNegocioGuard autocompraGuard;
    @PersistenceContext private EntityManager entityManager;
    /** M-QR: con un cobro por QR de ONVO abierto no se confirma efectivo (evita el doble cobro). */
    @Autowired(required = false) private com.hotclick.repository.CobroQrParadaRepository cobrosQr;

    public static final String MENSAJE_COBRO_QR_ABIERTO =
        "Este pedido tiene un cobro por QR abierto en la ruta del repartidor: no se puede confirmar efectivo hasta que "
            + "se cancele o venza.";

    /**
     * Quien llama tiene el pedido bloqueado (FOR UPDATE), igual que la creación del QR: las dos cosas no se cruzan.
     */
    private void exigirSinCobroQrAbierto(Pedido pedido) {
        if (cobrosQr != null && pedido.getId() != null
                && cobrosQr.existsByPedidoIdAndEstado(pedido.getId(), com.hotclick.model.CobroQrParada.CREADO)) {
            throw new IllegalStateException(MENSAJE_COBRO_QR_ABIERTO);
        }
    }

    /**
     * Confirma el pago de {@code pedido} (que está en un estado sin pago confirmado). Deja el pedido
     * en PAGADO o lanza {@link IllegalArgumentException}/{@link IllegalStateException} (400) sin tocar nada.
     */
    @Transactional
    public boolean confirmar(Pedido pedido, String estadoAnterior, String referenciaCruda) {
        exigirCompradorAjeno(pedido);
        String metodo = normalizarMetodo(pedido.getMetodoPago());
        Optional<Pago> pagoOpt = pagoSinPasarela(pedido);
        if (!METODOS_MANUALES.contains(metodo)) {
            throw new IllegalArgumentException(MENSAJE_METODO_NO_MANUAL);
        }
        exigirSinCobroQrAbierto(pedido);
        // S-041: sin Pago previo la contra entrega de Envío Normal tampoco la confirma el negocio, solo el ADMIN.
        if (pagoOpt.isEmpty()) verificarSinContraEntregaNormal(pedido);

        String referencia = limpiarReferencia(referenciaCruda);
        ComprobanteSinpe comprobante = null;
        if (referencia == null) {
            comprobante = comprobantePendiente(pedido).orElseThrow(
                () -> new IllegalArgumentException(MENSAJE_REFERENCIA_REQUERIDA));
        }
        boolean sobreventa = capturarPago(pedido, pagoOpt);
        Usuario actor = companyScope.getCurrentUser();
        if (pagoOpt.isEmpty()) {
            Pago manual = registrarPagoManual(pedido, metodo, actor);
            sobreventa = paymentService.revisarSobreventa(manual);
            if (!sobreventa) {
                consumirReservaSinPago(pedido);
                // S-041: el efectivo que cobra HotClick se acredita al negocio al confirmarlo.
                if (AggregatorService.esContraEntregaEnvioNormal(pedido)) paymentService.acreditarContraEntregaConfirmada(pedido, manual);
            }
        }
        if (sobreventa) {
            // MED-2: cobro sin stock. El punto común ya dejó el grupo en revisión y el pago en
            // reembolso pendiente; no se aprueba el comprobante ni se pisa la revisión con PAGADO.
            auditarSobreventa(pedido, estadoAnterior, metodo);
            return true;
        }

        if (comprobante != null) {
            comprobante.setEstado(Constants.COMPROBANTE_APROBADO);
            comprobante.setFechaResolucion(LocalDateTime.now(Constants.ZONA_CR));
            comprobante.setAdminId(actor != null ? actor.getId() : null);
            comprobante.setAdminEmail(actor != null ? actor.getCorreo() : null);
            comprobanteRepository.save(comprobante);
        }

        pedido.setEstadoPedido(Constants.PEDIDO_PAGADO);
        String evidencia = referencia != null ? "ref: " + referencia : "comprobante SINPE #" + comprobante.getId();
        auditar(pedido, estadoAnterior, Constants.PEDIDO_PAGADO, metodo, evidencia);
        return false;
    }

    /**
     * Efectivo con retiro en tienda (nace PENDIENTE_COMPROBANTE): el cliente paga al retirar, así que
     * {@code PENDIENTE_COMPROBANTE → ENTREGADO} es a la vez el cobro. El Pago queda CAPTURADO con
     * método EFECTIVO. Si el checkout dejó un {@link Pago} manual
     * pendiente, se captura y se confirma igual que en {@link #confirmar} (stock, billetera); siempre
     * queda auditado. La referencia es opcional.
     */
    @Transactional
    public boolean confirmarCobroAlRetirar(Pedido pedido, String estadoAnterior, String referenciaCruda) {
        exigirCompradorAjeno(pedido);
        if (!esEfectivoConRetiro(pedido)) {
            throw new IllegalArgumentException(String.format(PedidoEstadoMaquina.MENSAJE_PRIMERO_PAGO,
                estadoAnterior, Constants.PEDIDO_ENTREGADO));
        }
        String referencia = limpiarReferencia(referenciaCruda);
        Optional<Pago> pagoOpt = pagoSinPasarela(pedido);
        pagoOpt.ifPresent(p -> p.setMetodoPagoTipo(METODO_EFECTIVO));
        boolean sobreventa = capturarPago(pedido, pagoOpt);
        if (pagoOpt.isEmpty()) {
            sobreventa = paymentService.revisarSobreventa(
                registrarPagoManual(pedido, METODO_EFECTIVO, companyScope.getCurrentUser()));
            if (!sobreventa) consumirReservaSinPago(pedido);
        }
        if (sobreventa) {
            auditarSobreventa(pedido, estadoAnterior, METODO_EFECTIVO);
            return true;
        }
        pedido.setEstadoPedido(Constants.PEDIDO_ENTREGADO);
        auditar(pedido, estadoAnterior, Constants.PEDIDO_ENTREGADO, normalizarMetodo(pedido.getMetodoPago()),
            "cobro en efectivo al retirar" + (referencia != null ? " · ref: " + referencia : ""));
        return false;
    }

    private static final Set<String> ESTADOS_ENTREGABLES_POR_REPARTIDOR = Set.of(
        Constants.PEDIDO_PENDIENTE, Constants.PEDIDO_PENDIENTE_COMPROBANTE, Constants.PEDIDO_PAGADO,
        Constants.PEDIDO_CONFIRMADO, Constants.PEDIDO_PREPARANDO, Constants.PEDIDO_EN_PREPARACION,
        Constants.PEDIDO_LISTO_RETIRO, Constants.PEDIDO_ENVIADO);

    /**
     * S-041: el repartidor (enlace de ruta) entregó una contra entrega de Envío Normal. El pedido pasa a ENTREGADO sin
     * exigir PAGADO (el mensajero cobra al entregar); NO acredita nada: la billetera se acredita cuando el ADMIN
     * confirma el efectivo ({@link #confirmarEfectivoRecibido}). Idempotente si ya está ENTREGADO.
     */
    @Transactional
    public void entregarContraEntregaPorRepartidor(Pedido pedido) {
        if (!AggregatorService.esContraEntregaEnvioNormal(pedido)) {
            throw new IllegalArgumentException(MENSAJE_SOLO_CONTRA_ENTREGA_NORMAL);
        }
        String actual = PedidoEstadoMaquina.normalizarActual(pedido.getEstadoPedido());
        if (Constants.PEDIDO_ENTREGADO.equals(actual)) return;
        if (!ESTADOS_ENTREGABLES_POR_REPARTIDOR.contains(actual)) {
            throw new IllegalArgumentException("El pedido está en estado " + actual + " y no se puede entregar.");
        }
        pedido.setEstadoPedido(Constants.PEDIDO_ENTREGADO);
        PedidoFechaEntrega.registrarSiEntregado(pedido);
        auditar(pedido, actual, Constants.PEDIDO_ENTREGADO, normalizarMetodo(pedido.getMetodoPago()),
            "entregado por repartidor (cobro en efectivo pendiente de confirmar por HotClick)");
    }

    /**
     * S-041: el ADMIN confirma que recibió el efectivo de una contra entrega de Envío Normal ya ENTREGADA: se registra
     * el pago, se consume la reserva y se acredita al negocio el neto (subtotal − comisiones + envío). No repite.
     */
    @Transactional
    public void confirmarEfectivoRecibido(Pedido pedido) {
        if (!companyScope.isAdminIT() || companyScope.isImpersonating()) throw new ContraEntregaSoloPlataformaException();
        if (!AggregatorService.esContraEntregaEnvioNormal(pedido)) {
            throw new IllegalArgumentException(MENSAJE_SOLO_CONTRA_ENTREGA_NORMAL);
        }
        if (!Constants.PEDIDO_ENTREGADO.equals(PedidoEstadoMaquina.normalizarActual(pedido.getEstadoPedido()))) {
            throw new IllegalArgumentException("Solo se confirma el efectivo de un pedido ya entregado.");
        }
        exigirSinCobroQrAbierto(pedido);
        Optional<Pago> pagoOpt = pagoSinPasarela(pedido);
        if (pagoOpt.isPresent() && Constants.PAGO_CAPTURADO.equals(pagoOpt.get().getEstadoPago())) {
            throw new IllegalStateException("El efectivo de este pedido ya fue confirmado.");
        }
        boolean sobreventa = capturarPago(pedido, pagoOpt);
        if (pagoOpt.isEmpty()) {
            Pago manual = registrarPagoManual(pedido, normalizarMetodo(pedido.getMetodoPago()), companyScope.getCurrentUser());
            sobreventa = paymentService.revisarSobreventa(manual);
            if (!sobreventa) {
                consumirReservaSinPago(pedido);
                paymentService.acreditarContraEntregaConfirmada(pedido, manual);
            }
        }
        if (sobreventa) {
            auditarSobreventa(pedido, Constants.PEDIDO_ENTREGADO, normalizarMetodo(pedido.getMetodoPago()));
            return;
        }
        auditar(pedido, Constants.PEDIDO_ENTREGADO, Constants.PEDIDO_ENTREGADO, normalizarMetodo(pedido.getMetodoPago()),
            "efectivo contra entrega confirmado por HotClick y acreditado al negocio");
    }

    /**
     * G1b: el comprador de una compra online no puede ser del negocio vendedor (autocompra -> 403
     * AUTOCOMPRA_NEGOCIO). Los pedidos POS/MANUAL quedan fuera: su cliente lo elige el negocio.
     */
    private void exigirCompradorAjeno(Pedido pedido) {
        if (!OrigenPedido.ONLINE.codigo().equalsIgnoreCase(pedido.getOrigen())) return;
        autocompraGuard.exigirNoEsDelNegocio(pedido.getUsuarioFinal(), pedido.getEmpresaId());
        autocompraGuard.exigirNoEsDelNegocio(pedido.getUsuarioFinal(), pedidoGrupoService.delGrupo(pedido));
    }

    /** Efectivo con retiro en tienda. */
    public static boolean esEfectivoConRetiro(Pedido pedido) {
        String metodo = normalizarMetodo(pedido.getMetodoPago());
        return METODOS_COBRO_AL_RETIRAR.contains(metodo)
            && Constants.ENVIO_RETIRO.equalsIgnoreCase(pedido.getMetodoEnvio() == null ? "" : pedido.getMetodoEnvio().trim());
    }

    /**
     * fix2 (orden de locks Pago → Pedido): quien cambia el estado del pedido a PAGADO (o cobra al retirar) bloquea el
     * Pago del grupo ANTES del FOR UPDATE del pedido, igual que la captura y la cancelación. Con el pago ya bloqueado se
     * releen los pedidos del grupo (se leyeron antes del lock). Sin pago devuelve vacío y no bloquea nada. Debe correr
     * en la transacción del llamador.
     */
    public Optional<Pago> bloquearPagoAntesDelPedido(Pedido previo) {
        Optional<Pago> pagoOpt = pedidoGrupoService.pagoDelGrupo(previo).map(this::bloquearPago);
        if (pagoOpt.isPresent()) {
            for (Pedido p : pedidoGrupoService.delGrupo(previo)) {
                if (entityManager.contains(p)) entityManager.refresh(p);
            }
        }
        return pagoOpt;
    }

    /** 400 si el pago es de pasarela (misma regla y mensaje que {@code pagoSinPasarela}); lo llama el panel sin lock de pedido. */
    public void rechazarSiPasarela(Pago pago) {
        if (!esPagoManual(pago)) {
            throw new IllegalArgumentException(String.format(MENSAJE_PAGO_PASARELA, normalizarMetodo(pago.getProveedor())));
        }
    }

    /** El Pago del grupo, si existe; 400 si es de pasarela (tarjeta). */
    private Optional<Pago> pagoSinPasarela(Pedido pedido) {
        Optional<Pago> pagoOpt = pedidoGrupoService.pagoDelGrupo(pedido).map(this::bloquearPago);
        if (pagoOpt.isPresent() && !esPagoManual(pagoOpt.get())) {
            throw new IllegalArgumentException(String.format(MENSAJE_PAGO_PASARELA,
                normalizarMetodo(pagoOpt.get().getProveedor())));
        }
        return pagoOpt;
    }

    /** Captura el Pago manual pendiente y confirma el grupo (PAGADO, reservas, billetera). */
    private boolean capturarPago(Pedido pedido, Optional<Pago> pagoOpt) {
        if (pagoOpt.isEmpty()) return false;
        Pago pago = pagoOpt.get();
        verificarGrupoPropio(pedido);
        if (Constants.PAGO_CAPTURADO.equals(pago.getEstadoPago())) return false;
        verificarSinContraEntregaNormal(pedido);
        if (!Constants.PAGO_PENDIENTE.equals(pago.getEstadoPago())) {
            throw new IllegalStateException(String.format(MENSAJE_PAGO_CERRADO,
                String.valueOf(pago.getEstadoPago()).toLowerCase(Locale.ROOT)));
        }
        pago.setEstadoPago(Constants.PAGO_CAPTURADO);
        pago.setFechaActualizacion(LocalDateTime.now(Constants.ZONA_CR));
        pagoRepository.save(pago);
        return paymentService.confirmarPedido(pago) == PaymentOrderConfirmationService.Resultado.SOBREVENTA;
    }

    /**
     * F1: pedido de la tienda en efectivo sin Pago previo: el cobro manual consume la reserva (stock_actual,
     * stock_reservado y movimiento VENTA) por el mismo camino que la captura. Idempotente por
     * {@code stockDescontadoEn}. Un pedido sin reserva (MANUAL) no se toca: ese descuenta al entregarse (P-07).
     */
    private void consumirReservaSinPago(Pedido pedido) {
        paymentService.consumirReservaPagoManual(pedido);
    }

    private void auditarSobreventa(Pedido pedido, String anterior, String metodo) {
        pedido.setEstadoPedido(Constants.PEDIDO_REVISION_SOBREVENTA);
        auditar(pedido, anterior, Constants.PEDIDO_REVISION_SOBREVENTA, metodo,
            "cobro registrado sin stock: en revisión, reembolso pendiente");
    }

    private void auditar(Pedido pedido, String anterior, String nuevo, String metodo, String evidencia) {
        auditoria.registrar(ACCION_AUDITORIA, "PEDIDO", pedido.getId(), pedido.getEmpresaId(),
            String.format("Pedido %s: %s → %s · método %s · %s",
                pedido.getNumeroPedido(), anterior, nuevo, metodo, evidencia));
    }

    /**
     * Venta manual creada ya pagada ({@code PedidoManualFactory}): deja el {@link Pago} manual CAPTURADO
     * que habilita el despacho y la auditoría. Solo para métodos manuales y estados después del pago que
     * todavía se despachan; si no, no hace nada (el pedido se confirma después con referencia).
     */
    @Transactional
    public void registrarPagoAlCrear(Pedido pedido) {
        String metodo = normalizarMetodo(pedido.getMetodoPago());
        String estado = PedidoDespachoPolicy.normalizar(pedido.getEstadoPedido());
        if (!METODOS_MANUALES.contains(metodo) || !ESTADOS_PAGADOS_DESPACHABLES.contains(estado)) return;
        if (pedidoGrupoService.pagoDelGrupo(pedido).isPresent()) return;
        Usuario actor = companyScope.getCurrentUser();
        registrarPagoManual(pedido, metodo, actor);
        auditar(pedido, "(nuevo)", estado, metodo, "venta manual registrada como pagada al crearla");
    }

    /** Pago registrado a mano: proveedor MANUAL, CAPTURADO, mismo monto que el pedido (no cambia montos). */
    private Pago registrarPagoManual(Pedido pedido, String metodo, Usuario actor) {
        Usuario titular = pedido.getUsuarioFinal() != null ? pedido.getUsuarioFinal() : actor;
        if (titular == null) {
            throw new IllegalStateException("No se pudo registrar el pago: el pedido no tiene cliente.");
        }
        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
        Pago pago = new Pago();
        pago.setMerchantToken("MANUAL-" + UUID.randomUUID());
        pago.setMonto(pedido.getTotalPedido() != null ? pedido.getTotalPedido() : 0);
        pago.setMoneda("CRC");
        pago.setEstadoPago(Constants.PAGO_CAPTURADO);
        pago.setProveedor(Constants.PROVEEDOR_MANUAL);
        pago.setMetodoPagoTipo(metodo.length() > 30 ? metodo.substring(0, 30) : metodo);
        pago.setFechaCreacion(ahora);
        pago.setFechaActualizacion(ahora);
        pago.setPedido(pedido);
        pago.setUsuario(titular);
        pago.setEstado(Constants.ESTADO_ACTIVO);
        pagoRepository.save(pago);
        return pago;
    }

    /**
     * P-01: SINPE Móvil ya no es manual; se confirma solo por webhook ONVO (succeeded + GET), nunca con
     * referencia del vendedor. Se capturan a mano solo MANUAL y los cobros en mano (efectivo y contra
     * entrega, guardados con proveedor SINPE por herencia), y nunca un pago que ya tiene intent ONVO.
     * Contra entrega debe llegar acá para que aplique la regla de Envío Normal (403, solo plataforma).
     */
    static boolean esPagoManual(Pago pago) {
        if (Constants.PROVEEDOR_MANUAL.equalsIgnoreCase(pago.getProveedor())) return true;
        if (!Constants.PROVEEDOR_SINPE.equalsIgnoreCase(pago.getProveedor())) return false;
        String token = pago.getMerchantToken();
        if (token != null && token.startsWith("ONVOPI:")) return false;
        return pago.getPedido() != null
            && METODOS_MANUALES.contains(normalizarMetodo(pago.getPedido().getMetodoPago()));
    }

    static String normalizarMetodo(String metodo) {
        if (metodo == null) return "";
        return metodo.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
    }

    /** null si viene vacía; 400 si supera el largo máximo. Quita caracteres de control. */
    static String limpiarReferencia(String referencia) {
        if (referencia == null) return null;
        String limpia = CONTROL.matcher(referencia).replaceAll("").trim();
        if (limpia.isEmpty()) return null;
        if (limpia.length() > LARGO_MAXIMO_REFERENCIA) {
            throw new IllegalArgumentException(MENSAJE_REFERENCIA_LARGA);
        }
        return limpia;
    }

    private Optional<ComprobanteSinpe> comprobantePendiente(Pedido pedido) {
        if (pedido.getId() == null) return Optional.empty();
        return comprobanteRepository.findByPedidoId(pedido.getId())
            .map(this::bloquearComprobante)
            .filter(c -> Constants.COMPROBANTE_PENDIENTE.equals(c.getEstado()));
    }

    /**
     * P-02: confirmar el pago manual corría sin lock. Dos confirmaciones a la vez, o una confirmación
     * contra la limpieza TTL ({@code PagoExpiradoCancelador}, que sí toma FOR UPDATE y cancela), leían
     * PENDIENTE de una copia vieja y la última escritura pisaba a la otra (pago CANCELADO → CAPTURADO
     * con el stock ya liberado). {@code refresh} con PESSIMISTIC_WRITE hace SELECT ... FOR UPDATE y
     * además relee el estado (un query con @Lock devolvería la copia del contexto sin releerla), así
     * el chequeo de PENDIENTE que sigue se hace sobre el valor confirmado en la base.
     */
    private Pago bloquearPago(Pago pago) {
        if (entityManager.contains(pago)) {
            entityManager.refresh(pago, LockModeType.PESSIMISTIC_WRITE);
            return pago;
        }
        // Entidad suelta (fuera del contexto): no se salta el lock; se relee bloqueada desde la base.
        return pagoRepository.findByIdForUpdate(requerirId(pago.getId(), "Pago"))
            .orElseThrow(() -> new IllegalStateException("El pago " + pago.getId() + " ya no existe."));
    }

    private ComprobanteSinpe bloquearComprobante(ComprobanteSinpe comprobante) {
        if (entityManager.contains(comprobante)) {
            entityManager.refresh(comprobante, LockModeType.PESSIMISTIC_WRITE);
            return comprobante;
        }
        return comprobanteRepository.findByIdForUpdate(requerirId(comprobante.getId(), "Comprobante"))
            .orElseThrow(() -> new IllegalStateException("El comprobante " + comprobante.getId() + " ya no existe."));
    }

    private static Long requerirId(Long id, String entidad) {
        if (id == null) throw new IllegalStateException(entidad + " sin id: no se puede tomar el lock.");
        return id;
    }

    /**
     * confirmarPedido confirma y acredita el grupo entero: si algún paquete es contra entrega de Envío
     * Normal (la cobra el mensajero de HotClick), solo el ADMIN puede confirmar el pago.
     */
    private void verificarSinContraEntregaNormal(Pedido pedido) {
        if (companyScope.isAdminIT()) return;
        if (pedidoGrupoService.delGrupo(pedido).stream().anyMatch(AggregatorService::esContraEntregaEnvioNormal)) {
            throw new ContraEntregaSoloPlataformaException();
        }
    }

    private void verificarGrupoPropio(Pedido pedido) {
        if (companyScope.isAdminIT()) return;
        boolean ajeno = pedidoGrupoService.delGrupo(pedido).stream()
            .anyMatch(p -> !Objects.equals(p.getEmpresaId(), pedido.getEmpresaId()));
        if (ajeno) throw new IllegalArgumentException(MENSAJE_GRUPO_OTROS_NEGOCIOS);
    }
}
