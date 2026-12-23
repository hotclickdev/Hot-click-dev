package com.hotclick.service;

import com.hotclick.dto.ManualPedidoDTO;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.exception.DevolucionNoPermitidaException;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.service.pedido.PedidoDespachoVerificador;
import com.hotclick.service.pedido.PedidoDetailMapper;
import com.hotclick.service.pedido.PedidoEstadoMaquina;
import com.hotclick.service.pedido.PedidoFechaEntrega;
import com.hotclick.service.pedido.PedidoPagoManualService;
import com.hotclick.service.pedido.PedidoManualFactory;
import com.hotclick.service.pedido.PedidoNotificacionAppender;
import com.hotclick.service.telegram.TelegramTexto;
import com.hotclick.utils.Constants;
import org.hibernate.Hibernate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

@Service
public class PedidoService {

    private static final Pattern GUIA_VALIDA = Pattern.compile("[A-Z0-9-]{3,40}");

    private static final java.util.Set<String> RESERVA_ACTIVA = java.util.Set.of(
        Constants.PEDIDO_PENDIENTE, Constants.PEDIDO_PENDIENTE_COMPROBANTE, Constants.PEDIDO_PENDIENTE_APROBACION);

    public static final String MSG_MOTIVO_FORZAR = "Escribí el motivo para cancelar fuera de la política de devoluciones.";

    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private AuditoriaAdminRegistroService auditoria;
    @Autowired(required = false) @org.springframework.context.annotation.Lazy
    private com.hotclick.service.payment.PaymentNotificationsFacade notificacionesPago;
    @Autowired private NotificacionEmailService notificacionEmailService;
    /** Correo de pedido entregado al comprador (apagado por defecto). Opcional: algunas pruebas no lo cablean. */
    @Autowired(required = false) private com.hotclick.service.email.EntregaCorreoAviso entregaCorreoAviso;
    /** V299: cancelar el pedido anula su obligación de factura (si el recargo no se pagó). */
    @Autowired(required = false) @org.springframework.context.annotation.Lazy
    private com.hotclick.service.fiscal.obligacion.ObligacionFacturaService obligacionFactura;
    /** Correos de pedido cancelado por la tienda o por HotClick (apagados por defecto). Opcional: algunas pruebas no lo cablean. */
    @Autowired(required = false) private com.hotclick.service.email.EscenariosCorreoAviso escenariosCorreoAviso;
    @Autowired private TelegramService telegramService;
    @Autowired private TelegramNotificacionClienteService telegramNotificacionClienteService;
    @Autowired private PedidoManualFactory pedidoManualFactory;
    @Autowired private PedidoNotificacionAppender pedidoNotificacionAppender;
    @Autowired private PedidoDetailMapper pedidoDetailMapper;
    @Autowired private PedidoPagoManualService pedidoPagoManualService;
    @Autowired private PedidoDespachoVerificador despachoVerificador;
    @Autowired private com.hotclick.service.payment.StockReservationService stockReservationService;
    @Autowired private com.hotclick.service.pedido.PedidoManualEntregaStockService manualEntregaStock;
    @Autowired private com.hotclick.service.reembolso.ReembolsoStockService reposicionStock;
    @org.springframework.context.annotation.Lazy @Autowired
    private com.hotclick.service.payment.PaymentUserCancellationService pagoCancelacion;
    // Dependencia OBLIGATORIA: @PersistenceContext hace fallar el arranque si no hay EntityManagerFactory. La fase sin
    // locks de la cancelación depende del flush + refresh con lock; sin EntityManager no hay camino alternativo.
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;
    @Autowired(required = false)
    private com.hotclick.service.suscripcion.LockTimeoutPorFila lockTimeout;

    @Transactional(readOnly = true)
    public List<Pedido> paquetesDeLaCompra(Pedido pedido) {
        if (pedido.getCompra() == null) return List.of(pedido);
        Long compradorId = compradorDe(pedido);
        List<Pedido> paquetes = pedidoRepository.findPaquetesDeCompra(pedido.getCompra().getId()).stream()
            .filter(p -> Objects.equals(compradorId, compradorDe(p)))
            .toList();
        if (paquetes.isEmpty()) return List.of(pedido);
        pedidoRepository.cargarItemsDe(paquetes.stream().map(Pedido::getId).toList());
        return paquetes;
    }

    private static Long compradorDe(Pedido pedido) {
        return pedido.getUsuarioFinal() != null ? pedido.getUsuarioFinal().getId() : null;
    }

    @CacheEvict(value = "dashboard-metricas",
        key = "#pedido.empresa != null && #pedido.empresa.id != null ? #pedido.empresa.id.toString() : 'global'")
    @Transactional
    public Pedido crearPedido(Pedido pedido) {
        pedido.setNumeroPedido(Constants.generarNumeroPedido("ORD-"));
        pedido.setFechaPedido(LocalDateTime.now(Constants.ZONA_CR));
        if (pedido.getEstadoPedido() == null) {
            pedido.setEstadoPedido(Constants.PEDIDO_PENDIENTE);
        }
        pedido.setEstado(Constants.ESTADO_ACTIVO);
        PedidoFechaEntrega.registrarSiEntregado(pedido); // venta que nace ENTREGADO
        Pedido saved = pedidoRepository.save(pedido);

        String cliente = nombreClienteTelegram(saved);
        String metodo = saved.getMetodoPago() != null ? saved.getMetodoPago() : "—";
        // Ley 8968: el chat ops no recibe el nombre del cliente (el bot del negocio sí, abajo).
        telegramService.enviar(String.format(
                "🛒 *NUEVA COMPRA*\n\n*Pedido:* %s\n*Total:* ₡%,d\n*Pago:* %s\n*Estado:* %s",
                TelegramTexto.escaparMarkdown(saved.getNumeroPedido()),
                saved.getTotalPedido() != null ? saved.getTotalPedido() : 0,
                TelegramTexto.escaparMarkdown(metodo), TelegramTexto.escaparMarkdown(saved.getEstadoPedido())));
        if (saved.getEmpresa() != null) {
            telegramNotificacionClienteService.notificarVenta(saved.getEmpresa().getId(),
                saved.getNumeroPedido(), saved.getTotalPedido(), metodo, cliente, saved.getOrigen(),
                detalleItems(saved));
        }
        return saved;
    }

    // QA5-M-01: admin de plataforma llega con empresa=null; la clave sin null-safe tiraba SpEL después del
    // commit (pedido guardado + 400 → reintentos duplicados). Misma clave 'global' que DashboardService.
    @CacheEvict(value = "dashboard-metricas", key = "#empresa != null && #empresa.id != null ? #empresa.id.toString() : 'global'")
    @Transactional
    public Pedido crearPedidoManual(ManualPedidoDTO dto, Empresa empresa) {
        return pedidoManualFactory.crearPedidoManual(dto, empresa);
    }

    /** Estados que cierran la entrega y acreditan la venta al negocio (ENTREGADO, o COMPLETADO si se saltó ENTREGADO). */
    static boolean cierraEntrega(String estado) {
        return Constants.PEDIDO_ENTREGADO.equals(estado) || Constants.PEDIDO_COMPLETADO.equals(estado);
    }

    /** Cambio de estado sin referencia de pago (Telegram/copiloto): PAGADO manual queda rechazado (400). */
    @Transactional(noRollbackFor = com.hotclick.exception.CancelacionSolicitadaRegistradaException.class)
    public Pedido cambiarEstado(Long id, String nuevoEstado, String nota) {
        return cambiarEstado(id, nuevoEstado, nota, null);
    }

    /**
     * Cambio de estado manual (panel, Telegram/copiloto).
     * <ul>
     *   <li>Estado y transición contra la lista cerrada de {@link PedidoEstadoMaquina} (400).</li>
     *   <li>Despachar ({@code → ENVIADO}) o entregar ({@code → ENTREGADO}) exige pago verificado según
     *       {@link PedidoDespachoVerificador}: mira el Pago, no el estado del pedido (409, SEC-09).</li>
     *   <li>{@code → PAGADO}: confirmación manual con referencia ({@link PedidoPagoManualService}, 400).
     *       También si el pedido ya dice PAGADO pero no tiene pago verificado (datos viejos).</li>
     *   <li>Efectivo + retiro: {@code PENDIENTE_COMPROBANTE → ENTREGADO} registra el cobro.</li>
     * </ul>
     */
    // fix2: CancelacionSolicitadaRegistradaException no revierte: solo se lanza después de guardar la intención de
    // cancelar en el pago (V238) y sin otros cambios en esta transacción, para que esa intención quede durable.
    @Transactional(noRollbackFor = com.hotclick.exception.CancelacionSolicitadaRegistradaException.class)
    public Pedido cambiarEstado(Long id, String estadoSolicitado, String nota, String referenciaPago) {
        return aplicarCambio(id, estadoSolicitado, nota, referenciaPago, false);
    }

    /**
     * Cancelación fuera de la política de devoluciones: solo ADMIN de plataforma, con motivo. La solicitud se
     * audita ANTES y en transacción propia: si no se puede registrar no se toca nada, y el motivo queda aunque ONVO no
     * confirme el cierre del pago o la cancelación se rechace. El resultado se audita con la cancelación. La máquina de
     * estados sigue mandando: un pedido ya enviado o entregado tampoco se cancela por acá.
     */
    @Transactional(noRollbackFor = com.hotclick.exception.CancelacionSolicitadaRegistradaException.class)
    public Pedido cancelarForzado(Long id, String motivo, String nota) {
        if (!canceladoPorAdminPlataforma()) {
            throw new org.springframework.security.access.AccessDeniedException(
                "Solo un administrador puede forzar la cancelación.");
        }
        if (motivo == null || motivo.isBlank()) throw new IllegalArgumentException(MSG_MOTIVO_FORZAR);
        Pedido previo = pedidoRepository.findById(id)
            .orElseThrow(() -> new RecursoNoEncontradoException("Pedido no encontrado"));
        String estadoPrevio = previo.getEstadoPedido();
        Long empresaId = previo.getEmpresaId();
        auditoria.registrarAparte(AuditoriaAdminRegistroService.PEDIDO_CANCELACION_FORZADA, "PEDIDO", id, empresaId,
            "Solicitada fuera de la política de devoluciones. Estado previo: " + estadoPrevio
                + ". Motivo: " + motivo.trim());
        Pedido cancelado = aplicarCambio(id, Constants.PEDIDO_CANCELADO, nota, null, true);
        auditoria.registrar("PEDIDO_CAMBIO_ESTADO", "PEDIDO", id, empresaId,
            "Estado " + estadoPrevio + " → " + cancelado.getEstadoPedido() + " (forzado)");
        return cancelado;
    }

    private Pedido aplicarCambio(Long id, String estadoSolicitado, String nota, String referenciaPago, boolean forzar) {
        // fix2 (orden de locks): cancelar cierra el pago ONVO ANTES de bloquear el pedido. La intención se confirma
        // antes de la red, la red corre sin locks y el pago se bloquea antes que el pedido (mismo orden que la captura).
        var cierre = cerrarPagoAntesDelLock(id, estadoSolicitado, forzar);
        // QA5 MEDIO: FOR UPDATE serializa los PUT paralelos; el segundo ya ve el estado nuevo y no repite efectos.
        // fix2 (orden Pago → Pedido): PAGADO manual y cobro al retirar bloquean el pago ANTES que el pedido; un pago de
        // pasarela se rechaza (400) sin haber tomado el lock del pedido (antes: Pedido → Pago, deadlock con la captura).
        boolean pagoPrimero = bloquearPagoAntesDelPedido(id, estadoSolicitado);
        Pedido pedido = bloquearPedido(id, cierre != null || pagoPrimero || entityManager != null);
        if (cierre == com.hotclick.service.payment.PaymentUserCancellationService.CierrePanel.CANCELADO_CON_COBRO) {
            // El cobro llegó antes de confirmar: la captura ya canceló el pedido, liberó la reserva y dejó el pago en
            // REEMBOLSO_PENDIENTE. No se repiten efectos.
            return sinCambios(pedido);
        }
        String nuevoEstado = PedidoEstadoMaquina.validarEstado(estadoSolicitado);
        String estadoActual = PedidoEstadoMaquina.normalizarActual(pedido.getEstadoPedido());
        boolean mismoEstado = nuevoEstado.equals(estadoActual);
        if (mismoEstado && Constants.PEDIDO_CANCELADO.equals(nuevoEstado)) {
            // BAJO-05: repetir la cancelación es un conflicto (409), no un «Estado actualizado»; no toca nada.
            throw new com.hotclick.exception.PedidoYaCanceladoException();
        }
        if (mismoEstado && !(Constants.PEDIDO_PAGADO.equals(nuevoEstado) && !despachoVerificador.pagoVerificado(pedido))) {
            // Idempotente: pedir el estado en que ya está no transiciona, no toca stock, no reembolsa ni manda correo.
            return sinCambios(pedido);
        }
        if (Constants.PEDIDO_ENVIADO.equals(nuevoEstado) && !mismoEstado) {
            despachoVerificador.verificarDespachable(pedido);
        }
        boolean sobreventa = false;
        boolean cobroAlRetirar = Constants.PEDIDO_ENTREGADO.equals(nuevoEstado)
            && Constants.PEDIDO_PENDIENTE_COMPROBANTE.equals(estadoActual)
            && PedidoPagoManualService.esEfectivoConRetiro(pedido);
        if (cobroAlRetirar) {
            // Efectivo + retiro en tienda: el cliente paga al retirar (registra el cobro y lo audita).
            sobreventa = pedidoPagoManualService.confirmarCobroAlRetirar(pedido, estadoActual, referenciaPago);
        } else {
            PedidoEstadoMaquina.verificarTransicion(estadoActual, nuevoEstado);
            // Política de devoluciones, con el pedido bloqueado: si el negocio avisó la entrega primero, gana la entrega.
            if (Constants.PEDIDO_CANCELADO.equals(nuevoEstado) && !forzar) DevolucionNoPermitidaException.exigir(pedido);
            if (Constants.PEDIDO_ENTREGADO.equals(nuevoEstado) && !mismoEstado
                    && !Constants.PEDIDO_ENVIADO.equals(estadoActual)) {
                despachoVerificador.verificarDespachable(pedido);
            }
            if (Constants.PEDIDO_PAGADO.equals(nuevoEstado)
                    && (!mismoEstado || !despachoVerificador.pagoVerificado(pedido))) {
                sobreventa = pedidoPagoManualService.confirmar(pedido, estadoActual, referenciaPago);
            }
        }
        // MED-2: cobro manual sin stock → el pedido queda en revisión (no se despacha ni se entrega).
        if (sobreventa) nuevoEstado = Constants.PEDIDO_REVISION_SOBREVENTA;
        // CMP-1: cancelar un pedido que todavía no pagó devuelve sus unidades reservadas.
        // Si ya había pagado, consumió stockActual: se repone más abajo (F3b-012).
        boolean liberarReserva = Constants.PEDIDO_CANCELADO.equals(nuevoEstado) && !mismoEstado
            && RESERVA_ACTIVA.contains(estadoActual);
        // QA MEDIO: cancelar desde el panel cierra antes el link/intent ONVO (fail-closed, 409 si no se confirma).
        // Respaldo (la fase previa no corrió: el pedido cambió entre la lectura sin lock y el lock). Con el pedido ya
        // bloqueado NO se llama a ONVO ni se captura (invertiría pago → pedido): con pago, 409 reintentable.
        if (Constants.PEDIDO_CANCELADO.equals(nuevoEstado) && !mismoEstado && cierre == null) {
            pagoCancelacion.cerrarPagoOnvoAntesDeCancelar(pedido);
        }
        pedido.setEstadoPedido(nuevoEstado);
        PedidoFechaEntrega.registrarSiEntregado(pedido);
        if (liberarReserva && pedido.getStockReservadoEn() != null) {
            // fix2: el pedido ya está bloqueado (FOR UPDATE) y, si hubo pago, el pago antes que él. Un solo lock de
            // productos ordenado, sin catch por línea. Solo ESTE pedido (no se amplía la cancelación al grupo).
            stockReservationService.liberarReservasDeGrupoBloqueado(List.of(pedido));
        }
        // F3b-012: cancelar un pedido ya pagado (todavía no despachado) devuelve sus unidades, una sola vez.
        if (Constants.PEDIDO_CANCELADO.equals(nuevoEstado) && !RESERVA_ACTIVA.contains(estadoActual)) {
            reposicionStock.reponerPorCancelacion(this, pedido, operadorActual());
        }
        // P-07: pedido manual entregado → descuenta stock una sola vez (idempotente por stockDescontadoEn).
        if (Constants.PEDIDO_ENTREGADO.equals(nuevoEstado) && !mismoEstado) {
            manualEntregaStock.descontarSiCorresponde(this, pedido, operadorActual());
        }
        if (nota != null && !nota.isBlank()) {
            pedidoNotificacionAppender.appendNotificacion(pedido, nuevoEstado, nota);
        }
        pedido = pedidoRepository.save(pedido);
        // S-046: ENVIADO → COMPLETADO también cierra el pedido sin pasar por ENTREGADO; acredita igual (idempotente).
        if (Constants.PEDIDO_CANCELADO.equals(nuevoEstado) && !mismoEstado && obligacionFactura != null) {
            obligacionFactura.anularPorPedido(pedido.getId(), "CANCELACION");
        }
        boolean cierraEntrega = cierraEntrega(nuevoEstado);
        if (cierraEntrega && !mismoEstado && notificacionesPago != null) {
            notificacionesPago.onPedidoEntregado(pedido); // dueño 2026-12-14: el negocio recibe el dinero al entregar
        }
        Hibernate.initialize(pedido.getItems());
        // Inicializar proxy LAZY de usuarioFinal para que el @Async email no falle
        if (pedido.getUsuarioFinal() != null) { pedido.getUsuarioFinal().getCorreo(); }
        if (pedido.getBodega() != null) { pedido.getBodega().getNombreBodega(); } // evita LazyInitializationException al serializar la respuesta
        // G08/G09: con el correo de entrega encendido, el comprador recibe «fue entregado» (o «confirmá que lo
        // recibiste» si es envío propio) aunque no haya nota; la nota va adentro y no sale el seguimiento genérico.
        boolean correoEntrega = cierraEntrega && !mismoEstado && entregaCorreoAviso != null
            && entregaCorreoAviso.pedidoEntregado(pedido, nota);
        // Fase (c): con el correo de cancelación encendido, el comprador recibe quién canceló y el motivo (la nota va
        // adentro) y no sale además el seguimiento genérico; el negocio recibe su propia confirmación.
        boolean correoCancelacion = Constants.PEDIDO_CANCELADO.equals(nuevoEstado) && !mismoEstado && escenariosCorreoAviso != null
            && escenariosCorreoAviso.pedidoCancelado(pedido, canceladoPorAdminPlataforma()
                ? com.hotclick.service.email.CancelacionCorreoDatos.Quien.HOTCLICK
                : com.hotclick.service.email.CancelacionCorreoDatos.Quien.TIENDA,
                nota, !RESERVA_ACTIVA.contains(estadoActual));
        if (!correoEntrega && !correoCancelacion && nota != null && !nota.isBlank()) {
            notificacionEmailService.enviarSeguimientoEstado(pedido, nota);
        }
        return pedido;
    }

    /**
     * fix2: fase sin locks de la cancelación desde el panel. Solo corre si se pide CANCELADO, el pedido existe y la
     * transición es válida con el estado leído sin lock; si no, devuelve null y decide el camino normal bajo lock.
     */
    private com.hotclick.service.payment.PaymentUserCancellationService.CierrePanel cerrarPagoAntesDelLock(
            Long id, String estadoSolicitado, boolean forzar) {
        if (pagoCancelacion == null || id == null) return null;
        String nuevo;
        try {
            nuevo = PedidoEstadoMaquina.validarEstado(estadoSolicitado);
        } catch (RuntimeException e) {
            return null;
        }
        if (!Constants.PEDIDO_CANCELADO.equals(nuevo)) return null;
        Pedido previo = pedidoRepository.findById(id).orElse(null);
        if (previo == null) return null;
        String actual = PedidoEstadoMaquina.normalizarActual(previo.getEstadoPedido());
        if (Constants.PEDIDO_CANCELADO.equals(actual)) return null;
        try {
            PedidoEstadoMaquina.verificarTransicion(actual, Constants.PEDIDO_CANCELADO);
        } catch (RuntimeException e) {
            return null;
        }
        // Antes de tocar ONVO: si la política no lo permite no se cierra ningún cobro.
        if (!forzar) DevolucionNoPermitidaException.exigir(previo);
        return pagoCancelacion.cerrarPagoOnvoAntesDeCancelarSinLocks(previo);
    }

    /**
     * @return true si bloqueó el pago del grupo (el pedido leído sin lock queda en la sesión: hay que releerlo bajo lock).
     */
    private boolean bloquearPagoAntesDelPedido(Long id, String estadoSolicitado) {
        if (id == null) return false;
        String nuevo;
        try {
            nuevo = PedidoEstadoMaquina.validarEstado(estadoSolicitado);
        } catch (RuntimeException e) {
            return false;
        }
        boolean pagado = Constants.PEDIDO_PAGADO.equals(nuevo);
        boolean entregado = Constants.PEDIDO_ENTREGADO.equals(nuevo);
        if (!pagado && !entregado) return false;
        Pedido previo = pedidoRepository.findById(id).orElse(null);
        if (previo == null) return false; // bloquearPedido responde 404
        if (entregado && !(Constants.PEDIDO_PENDIENTE_COMPROBANTE.equals(
                PedidoEstadoMaquina.normalizarActual(previo.getEstadoPedido()))
                && PedidoPagoManualService.esEfectivoConRetiro(previo))) {
            return false;
        }
        var pago = pedidoPagoManualService.bloquearPagoAntesDelPedido(previo);
        if (pagado && pago.isPresent()) {
            // Mismo criterio que el resto del método: PAGADO sobre PAGADO ya verificado es idempotente (no confirma).
            boolean mismoEstado = Constants.PEDIDO_PAGADO.equals(PedidoEstadoMaquina.normalizarActual(previo.getEstadoPedido()));
            if (!mismoEstado || !despachoVerificador.pagoVerificado(previo)) {
                pedidoPagoManualService.rechazarSiPasarela(pago.get()); // 400 sin haber tomado el lock del pedido
            }
        }
        return pago.isPresent();
    }

    /**
     * FOR UPDATE del pedido. Si la fase previa o quien llama ya lo cargó en la sesión, el SELECT con lock devuelve esa misma copia sin
     * actualizarla: se relee (refresh) ya con el lock tomado para decidir con el estado actual.
     */
    private Pedido bloquearPedido(Long id, boolean refrescar) {
        if (lockTimeout != null) lockTimeout.aplicar();
        if (refrescar && entityManager == null) {
            // Fail-closed: nunca decidir la cancelación con una copia vieja del pedido (solo pasa fuera de Spring).
            throw new IllegalStateException("PedidoService sin EntityManager: no se puede releer el pedido bloqueado");
        }
        // Los cambios de la fase previa (p. ej. la captura que canceló el pedido) se escriben antes de releer.
        if (refrescar) entityManager.flush();
        Pedido pedido = pedidoRepository.findByIdForUpdate(id)
            .orElseThrow(() -> new RecursoNoEncontradoException("Pedido no encontrado"));
        if (refrescar) {
            // findByIdForUpdate ya tomó el lock; si devolvió la copia de la sesión, se relee con el lock tomado.
            entityManager.refresh(pedido);
        }
        return pedido;
    }

    /** S-041: el ADMIN confirma el efectivo de una contra entrega de Envío Normal ya entregada (acredita al negocio). */
    @Transactional
    public Pedido confirmarEfectivoContraEntrega(Long id) {
        Pedido pedido = bloquearPedido(id, false);
        pedidoPagoManualService.confirmarEfectivoRecibido(pedido);
        return pedidoRepository.save(pedido);
    }

    /** S-041: entrega por enlace de repartidor; no acredita (lo hace la confirmación del ADMIN). */
    @Transactional
    public Pedido entregarContraEntregaPorRepartidor(Long id) {
        Pedido pedido = bloquearPedido(id, false);
        pedidoPagoManualService.entregarContraEntregaPorRepartidor(pedido);
        return pedidoRepository.save(pedido);
    }

    /** true si quien cambia el estado es un administrador de la plataforma (no el negocio dueño del pedido). */
    private static boolean canceladoPorAdminPlataforma() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private static String operadorActual() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : null;
    }

    private static Pedido sinCambios(Pedido pedido) {
        Hibernate.initialize(pedido.getItems());
        if (pedido.getUsuarioFinal() != null) { pedido.getUsuarioFinal().getCorreo(); }
        if (pedido.getBodega() != null) { pedido.getBodega().getNombreBodega(); }
        return pedido;
    }

    // ESC-7: el «no existe» no marca rollback-only la transacción del llamador (si no, 500 en vez de 404).
    @Transactional(readOnly = true, noRollbackFor = RecursoNoEncontradoException.class)
    public Pedido buscarPorId(Long id) {
        return pedidoRepository.findByIdWithDetails(id)
            .orElseThrow(() -> new RecursoNoEncontradoException("Pedido no encontrado"));
    }

    @Transactional(readOnly = true)
    public Page<Pedido> listarPorUsuario(Long usuarioId, Pageable pageable) {
        Page<Pedido> pagina = pedidoRepository.findPaginaDelComprador(usuarioId, pageable);
        if (pagina.hasContent()) {
            pedidoRepository.cargarItemsDe(pagina.getContent().stream().map(Pedido::getId).toList());
        }
        return pagina;
    }

    @Transactional(readOnly = true)
    public List<Pedido> listarPendientes(Long empresaId) {
        if (empresaId != null) {
            // JOIN FETCH items en una sola query — elimina N+1 del .size() anterior
            return pedidoRepository.findByEmpresaIdAndEstadoPedidoWithItems(
                empresaId, Constants.PEDIDO_PENDIENTE, Constants.ESTADO_ACTIVO);
        }
        return pedidoRepository.findByEstadoPedidoAndEstado(Constants.PEDIDO_PENDIENTE, Constants.ESTADO_ACTIVO);
    }

    /**
     * Guía / envío: si el pedido ya está ENVIADO solo se corrige la guía. Si no, exige pago verificado
     * (409) y que la transición a ENVIADO sea válida (400; p. ej. no desde ENTREGADO o COMPLETADO).
     */
    private static String guiaNormalizada(String numeroGuia) {
        String guia = numeroGuia == null ? "" : numeroGuia.trim().toUpperCase(Locale.ROOT);
        if (!GUIA_VALIDA.matcher(guia).matches()) {
            throw new IllegalArgumentException("Número de guía no válido");
        }
        return guia;
    }

    private void verificarDespachoConGuia(Pedido pedido) {
        String estadoActual = PedidoEstadoMaquina.normalizarActual(pedido.getEstadoPedido());
        if (Constants.PEDIDO_ENVIADO.equals(estadoActual)) return;
        despachoVerificador.verificarDespachable(pedido);
        PedidoEstadoMaquina.verificarTransicion(estadoActual, Constants.PEDIDO_ENVIADO);
    }

    /**
     * Mismo FOR UPDATE que la cancelación y el reembolso: gana el primero que toma el pedido y el otro decide con el
     * estado ya confirmado. Si la guía llega primero, el pedido queda ENVIADO: ya no se cancela ni se devuelve el dinero.
     */
    private Pedido bloquearParaDespachar(Long id) {
        return bloquearPedido(id, entityManager != null);
    }

    @Transactional
    public Pedido asignarGuia(Long id, String numeroGuia) {
        String guia = guiaNormalizada(numeroGuia);
        Pedido pedido = bloquearParaDespachar(id);
        verificarDespachoConGuia(pedido);
        pedido.setNumeroGuia(guia);
        pedido.setUrlTracking("https://rastreo.correos.go.cr/?codigo=" + guia);
        pedido.setFechaEnvio(LocalDateTime.now(Constants.ZONA_CR));
        pedido.setEstadoPedido(Constants.PEDIDO_ENVIADO);
        pedido = pedidoRepository.save(pedido);
        Hibernate.initialize(pedido.getItems());
        if (pedido.getUsuarioFinal() != null) { pedido.getUsuarioFinal().getCorreo(); }
        if (pedido.getBodega() != null) { pedido.getBodega().getNombreBodega(); }
        notificacionEmailService.enviarNotificacionGuia(pedido);
        return pedido;
    }

    /** El costo informado por el negocio debe ser >= 0 y no exceder lo cobrado al comprador en este pedido. */
    static void validarCostoEnvioInformado(Pedido pedido, Integer costoEnvio) {
        if (costoEnvio == null) return;
        int cobrado = Math.max(0, pedido.getCostoEnvio() != null ? pedido.getCostoEnvio() : 0);
        if (costoEnvio < 0) {
            throw new IllegalArgumentException("El costo de envío no puede ser negativo.");
        }
        if (costoEnvio > cobrado) {
            throw new IllegalArgumentException("El costo de envío no puede ser mayor al cobrado al comprador en este pedido.");
        }
    }

    @Transactional
    public Pedido procesarEnvio(Long id, String guia, Integer costoEnvio) {
        Pedido pedido = bloquearParaDespachar(id);
        verificarDespachoConGuia(pedido);
        validarCostoEnvioInformado(pedido, costoEnvio);
        pedido.setNumeroGuia(guia);
        pedido.setUrlTracking("https://rastreo.correos.go.cr/?codigo=" + guia);
        pedido.setFechaEnvio(LocalDateTime.now(Constants.ZONA_CR));
        // El costo de envío registrado es el cobrado al comprador en el checkout: el costo informado por el
        // negocio se valida pero no lo reemplaza (es la base de la comisión).
        pedido.setEstadoPedido(Constants.PEDIDO_ENVIADO);
        pedido = pedidoRepository.save(pedido);
        Hibernate.initialize(pedido.getItems());
        if (pedido.getUsuarioFinal() != null) { pedido.getUsuarioFinal().getCorreo(); }
        if (pedido.getBodega() != null) { pedido.getBodega().getNombreBodega(); }
        notificacionEmailService.enviarNotificacionGuia(pedido);
        return pedido;
    }

    @Transactional
    public void eliminarPedido(Long id) {
        Pedido pedido = pedidoRepository.findById(id)
            .orElseThrow(() -> new RecursoNoEncontradoException("Pedido no encontrado"));
        pedidoRepository.delete(pedido);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listarResumenPaginado(int page, int size) {
        return pedidoDetailMapper.listarResumenPaginado(page, size);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listarResumenPaginadoPorEmpresa(int page, int size, Long empresaId) {
        return pedidoDetailMapper.listarResumenPaginadoPorEmpresa(page, size, empresaId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listarTodosConDetallesByEmpresa(Long empresaId) {
        return pedidoDetailMapper.listarTodosConDetallesByEmpresa(empresaId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listarTodosConDetalles() {
        return pedidoDetailMapper.listarTodosConDetalles();
    }

    private static String nombreClienteTelegram(Pedido saved) {
        if (saved.getClienteNombre() != null) return saved.getClienteNombre();
        if (saved.getUsuarioFinal() != null) return saved.getUsuarioFinal().getNombre();
        return "Invitado";
    }

    private static String detalleItems(Pedido pedido) {
        if (pedido.getItems() == null || !Hibernate.isInitialized(pedido.getItems()) || pedido.getItems().isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (PedidoItem item : pedido.getItems()) {
            if (!sb.isEmpty()) sb.append('\n');
            int cantidad = item.getCantidad() != null ? item.getCantidad() : 1;
            sb.append("• ").append(cantidad).append(" × ").append(TelegramTexto.escaparMarkdown(nombreItem(item)));
        }
        return sb.toString();
    }

    private static String nombreItem(PedidoItem item) {
        if (item.getProducto() == null || !Hibernate.isInitialized(item.getProducto())) return "Producto";
        String nombre = item.getProducto().getNombreProducto();
        return nombre != null ? nombre : "Producto";
    }
}
