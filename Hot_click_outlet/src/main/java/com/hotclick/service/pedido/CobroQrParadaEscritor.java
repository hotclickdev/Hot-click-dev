package com.hotclick.service.pedido;

import com.hotclick.model.CobroQrParada;
import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.RutaEntregaPedido;
import com.hotclick.repository.CobroQrParadaRepository;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.AggregatorService;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.OnvoService;
import com.hotclick.service.PaymentService;
import com.hotclick.service.payment.PedidoGrupoService;
import com.hotclick.service.pedido.RutaEntregaService.CobroQrPublico;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * M-QR: escrituras en la base del cobro por QR de una parada. Sin llamadas a ONVO (las hace
 * {@link CobroQrRepartidorService} fuera de la transacción). Orden de locks: pedido (FOR UPDATE) y después el cobro,
 * igual que la confirmación de efectivo, que también bloquea el pedido primero.
 */
@Service
public class CobroQrParadaEscritor {

    private static final Logger log = LoggerFactory.getLogger(CobroQrParadaEscritor.class);

    static final int MONTO_MIN_CRC = 100;
    static final int MONTO_MAX_CRC = 10_000_000;
    static final int VIGENCIA_MINUTOS = 15;
    /** Un QR que vence en menos de esto ya no se reutiliza: se cierra y se crea otro. */
    static final int MARGEN_REUSO_SEGUNDOS = 60;
    /** Un QR nuevo por parada por minuto. */
    static final int FRECUENCIA_SEGUNDOS = 60;

    static final String MSG_NO_DISPONIBLE = "Este enlace de ruta no está disponible.";
    static final String MSG_PARADA_CERRADA = "Esta parada ya está cerrada.";
    static final String MSG_YA_PAGADO = "Este pedido ya está pagado: solo hay que entregarlo.";
    static final String MSG_NO_ADMITE = "Este pedido no admite cobro por QR. Cobrá en efectivo.";
    static final String MSG_YA_ABIERTO = "Ya hay un QR abierto para esta parada.";
    static final String MSG_MONTO_CAMBIO = "El monto del pedido cambió. Volvé a intentar.";
    static final String MSG_SIN_QR = "Esta parada no tiene un QR abierto.";
    static final String MSG_FRECUENCIA = "Esperá un minuto antes de generar otro QR para esta parada.";

    /** 409: el estado de la parada o del pedido no permite la operación. El mensaje se muestra al repartidor. */
    public static class CobroQrConflictoException extends RuntimeException {
        public CobroQrConflictoException(String m) { super(m); }
    }

    /** 429: un QR nuevo por parada por minuto. */
    public static class CobroQrFrecuenciaException extends RuntimeException {
        public CobroQrFrecuenciaException() { super(MSG_FRECUENCIA); }
    }

    /** Lo que se leyó antes de llamar a ONVO. {@code vigente}: QR abierto que se reutiliza; {@code vencidoId}: hay que cerrarlo. */
    public record Prevalidacion(Long pedidoId, Long rutaId, int monto, String numeroPedido,
                                CobroQrPublico vigente, Long vencidoId, String vencidoSesion) {}

    public record Abierto(Long id, String sesion) {}

    public enum Confirmacion { PAGADO, DUPLICADO, CONFLICTO }

    private final RutaEntregaService rutas;
    private final CobroQrParadaRepository repo;
    private final PedidoRepository pedidos;
    private final PagoRepository pagos;
    private final PedidoGrupoService grupos;
    private final PaymentService paymentService;
    private final AuditoriaAdminRegistroService auditoria;

    public CobroQrParadaEscritor(RutaEntregaService rutas, CobroQrParadaRepository repo, PedidoRepository pedidos,
                                 PagoRepository pagos, PedidoGrupoService grupos, @Lazy PaymentService paymentService,
                                 AuditoriaAdminRegistroService auditoria) {
        this.rutas = rutas;
        this.repo = repo;
        this.pedidos = pedidos;
        this.pagos = pagos;
        this.grupos = grupos;
        this.paymentService = paymentService;
        this.auditoria = auditoria;
    }

    /** Vacío si el token no vale, la ruta no está activa o el pedido no es de esa ruta (404 idéntico). */
    @Transactional(readOnly = true)
    public Optional<Prevalidacion> prevalidar(String token, Long pedidoId, LocalDateTime ahora) {
        Optional<RutaEntregaPedido> parada = rutas.paradaActiva(token, pedidoId);
        if (parada.isEmpty()) return Optional.empty();
        Pedido p = parada.get().getPedido();
        int monto = validarCobrable(parada.get(), p);
        Long rutaId = parada.get().getRuta().getId();
        Optional<CobroQrParada> abierto = repo.findFirstByPedidoIdAndEstado(p.getId(), CobroQrParada.CREADO);
        if (abierto.isPresent() && abierto.get().vigenteEn(ahora.plusSeconds(MARGEN_REUSO_SEGUNDOS))) {
            return Optional.of(new Prevalidacion(p.getId(), rutaId, monto, p.getNumeroPedido(),
                RutaEntregaService.vistaAbierta(abierto.get()), null, null));
        }
        if (abierto.isEmpty()) {
            repo.findFirstByPedidoIdOrderByCreadoEnDesc(p.getId())
                .filter(u -> u.getCreadoEn() != null && u.getCreadoEn().isAfter(ahora.minusSeconds(FRECUENCIA_SEGUNDOS)))
                .ifPresent(u -> { throw new CobroQrFrecuenciaException(); });
        }
        CobroQrParada vencido = abierto.orElse(null);
        return Optional.of(new Prevalidacion(p.getId(), rutaId, monto, p.getNumeroPedido(), null,
            vencido == null ? null : vencido.getId(), vencido == null ? null : vencido.getOnvoSessionId()));
    }

    /**
     * Guarda el QR recién creado en ONVO, con el pedido bloqueado y las reglas vueltas a mirar: si en el medio se
     * confirmó el efectivo, se cerró la parada o se revocó la ruta, lanza y quien llama expira la sesión en ONVO.
     */
    @Transactional
    public CobroQrPublico registrar(String token, Long pedidoId, int montoEsperado, OnvoService.OnvoCheckoutSession sesion,
                                    LocalDateTime ahora) {
        RutaEntregaPedido parada = rutas.paradaActiva(token, pedidoId)
            .orElseThrow(() -> new CobroQrConflictoException(MSG_NO_DISPONIBLE));
        Pedido p = pedidos.findByIdForUpdate(pedidoId).orElseThrow(() -> new CobroQrConflictoException(MSG_NO_DISPONIBLE));
        int monto = validarCobrable(parada, p);
        if (monto != montoEsperado) throw new CobroQrConflictoException(MSG_MONTO_CAMBIO);
        if (repo.existsByPedidoIdAndEstado(pedidoId, CobroQrParada.CREADO)) throw new CobroQrConflictoException(MSG_YA_ABIERTO);
        CobroQrParada c = new CobroQrParada();
        c.setPedidoId(pedidoId);
        c.setRutaId(parada.getRuta().getId());
        c.setMontoCrc(monto);
        c.setOnvoSessionId(sesion.id());
        c.setUrl(sesion.url());
        c.setEstado(CobroQrParada.CREADO);
        c.setCreadoEn(ahora);
        c.setExpiraEn(ahora.plusMinutes(VIGENCIA_MINUTOS));
        c = repo.saveAndFlush(c);
        auditoria.registrar("COBRO_QR_REPARTIDOR_CREAR", "PEDIDO", pedidoId, p.getEmpresaId(),
            "Pedido " + p.getNumeroPedido() + ": QR de ONVO por ₡" + monto + " desde la ruta " + c.getRutaId());
        return RutaEntregaService.vistaAbierta(c);
    }

    /** Vacío si el token o la parada no valen (404); 409 si la parada no tiene un QR abierto. */
    @Transactional(readOnly = true)
    public Optional<Abierto> abiertoDeParada(String token, Long pedidoId) {
        if (rutas.paradaActiva(token, pedidoId).isEmpty()) return Optional.empty();
        CobroQrParada c = repo.findFirstByPedidoIdAndEstado(pedidoId, CobroQrParada.CREADO)
            .orElseThrow(() -> new CobroQrConflictoException(MSG_SIN_QR));
        return Optional.of(new Abierto(c.getId(), c.getOnvoSessionId()));
    }

    /** Cierra un QR abierto ya expirado en ONVO (CANCELADO o EXPIRADO). false si ya no estaba abierto. */
    @Transactional
    public boolean cerrarSinCobro(Long cobroId, String estadoFinal, LocalDateTime ahora) {
        CobroQrParada previo = repo.findById(cobroId).orElse(null);
        if (previo == null) return false;
        pedidos.findByIdForUpdate(previo.getPedidoId());
        CobroQrParada c = repo.findByIdForUpdate(cobroId).orElse(null);
        if (c == null || !c.abierto()) return false;
        c.setEstado(estadoFinal);
        c.setCerradoEn(ahora);
        repo.save(c);
        return true;
    }

    /**
     * ONVO ya confirmó por GET el cobro del QR. Si el pedido sigue siendo una contra entrega sin pago, deja de ser
     * efectivo: Pago ONVO CAPTURADO, método ONVO (liquidación de tarjeta) y la billetera sigue el camino normal de una
     * venta en línea (se acredita al entregar). Si el pedido ya tenía pago o se canceló, el cobro queda
     * PAGADO_CONFLICTO con alerta para que el admin lo reembolse: nunca se acredita dos veces.
     */
    @Transactional
    public Confirmacion confirmarPago(Long cobroId, String intentId, LocalDateTime ahora) {
        CobroQrParada previo = repo.findById(cobroId).orElseThrow(() -> new IllegalStateException("Cobro QR inexistente"));
        Pedido p = pedidos.findByIdForUpdate(previo.getPedidoId())
            .orElseThrow(() -> new IllegalStateException("Pedido del cobro QR inexistente"));
        CobroQrParada c = repo.findByIdForUpdate(cobroId).orElseThrow(() -> new IllegalStateException("Cobro QR inexistente"));
        if (c.pagado()) return Confirmacion.DUPLICADO;
        c.setCerradoEn(ahora);
        if (!sePuedePasarAPagoEnLinea(p)) {
            c.setEstado(CobroQrParada.PAGADO_CONFLICTO);
            repo.save(c);
            log.error("[ALERTA-PAGO] Cobro por QR {} pagado en ONVO pero el pedido ya tenía pago o estaba cancelado: reembolso manual",
                c.getId());
            auditoria.registrar("COBRO_QR_REPARTIDOR_CONFLICTO", "PEDIDO", p.getId(), p.getEmpresaId(),
                "Pedido " + p.getNumeroPedido() + ": cobro por QR de ₡" + c.getMontoCrc() + " sin aplicar, reembolso pendiente");
            return Confirmacion.CONFLICTO;
        }
        Pago pago = new Pago();
        pago.setMerchantToken(c.getOnvoSessionId());
        pago.setMonto(c.getMontoCrc());
        pago.setMoneda("CRC");
        pago.setEstadoPago(Constants.PAGO_CAPTURADO);
        pago.setProveedor(Constants.PROVEEDOR_ONVO);
        pago.setMetodoPagoTipo(Constants.PROVEEDOR_ONVO);
        pago.setOnvoPaymentIntentId(intentId);
        pago.setFechaCreacion(ahora);
        pago.setFechaActualizacion(ahora);
        pago.setPedido(p);
        pago.setUsuario(p.getUsuarioFinal());
        pago.setEstado(Constants.ESTADO_ACTIVO);
        pagos.save(pago);

        String anterior = p.getEstadoPedido();
        p.setMetodoPago(Constants.PROVEEDOR_ONVO);
        if (Constants.PEDIDO_PENDIENTE.equals(anterior) || Constants.PEDIDO_PENDIENTE_COMPROBANTE.equals(anterior)) {
            p.setEstadoPedido(Constants.PEDIDO_PAGADO);
        }
        boolean sobreventa = paymentService.revisarSobreventa(pago);
        if (!sobreventa) {
            paymentService.consumirReservaPagoManual(p);
            // Con el método ya en ONVO, el punto común sigue el camino de una venta en línea (acredita al entregar).
            paymentService.acreditarContraEntregaConfirmada(p, pago);
        }
        pedidos.save(p);
        c.setEstado(CobroQrParada.PAGADO);
        repo.save(c);
        auditoria.registrar("COBRO_QR_REPARTIDOR_PAGADO", "PEDIDO", p.getId(), p.getEmpresaId(),
            "Pedido " + p.getNumeroPedido() + ": " + anterior + " · pagado por QR de ONVO ₡" + c.getMontoCrc()
                + (sobreventa ? " · sin stock, en revisión" : " · deja de ser efectivo"));
        log.info("[cobro-qr] Cobro por QR pagado id={} pedido={}", c.getId(), p.getId());
        return Confirmacion.PAGADO;
    }

    /** Contra entrega de Envío Normal, sin pago, sola en su grupo, no cancelada y con comprador. */
    private boolean sePuedePasarAPagoEnLinea(Pedido p) {
        return AggregatorService.esContraEntregaEnvioNormal(p)
            && !Constants.PEDIDO_CANCELADO.equals(PedidoEstadoMaquina.normalizarActual(p.getEstadoPedido()))
            && p.getUsuarioFinal() != null
            && grupos.delGrupo(p).size() <= 1
            && grupos.pagoDelGrupo(p).isEmpty();
    }

    /** Monto a cobrar por QR (el efectivo pendiente) o 409 con el motivo. */
    private int validarCobrable(RutaEntregaPedido parada, Pedido p) {
        if (!RutaEntregaPedido.PENDIENTE.equals(parada.getResultado())) throw new CobroQrConflictoException(MSG_PARADA_CERRADA);
        long monto = rutas.cobrarEfectivo(p);
        if (monto <= 0) throw new CobroQrConflictoException(MSG_YA_PAGADO);
        if (monto < MONTO_MIN_CRC || monto > MONTO_MAX_CRC || !sePuedePasarAPagoEnLinea(p)
                || (p.getEmpresa() != null && p.getEmpresa().isCobrosPausados())) {
            throw new CobroQrConflictoException(MSG_NO_ADMITE);
        }
        return (int) monto;
    }
}
