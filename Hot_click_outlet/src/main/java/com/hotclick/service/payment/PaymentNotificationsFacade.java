package com.hotclick.service.payment;

import com.hotclick.model.OrigenPedido;
import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.service.AggregatorService;
import com.hotclick.utils.Constants;
import com.hotclick.service.NotificacionEmailService;
import com.hotclick.service.VentaAvisoService;
import com.hotclick.service.WebhookDispatcherService;
import com.hotclick.service.analytics.PostHogCaptureService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;

@Service
public class PaymentNotificationsFacade {

    private static final Logger log = LoggerFactory.getLogger(PaymentNotificationsFacade.class);

    @Autowired private NotificacionEmailService notificacionEmailService;
    @Autowired private VentaAvisoService        ventaAvisoService;
    @Autowired private WebhookDispatcherService webhookDispatcher;
    @Autowired private AggregatorService        aggregatorService;
    @Autowired(required = false) @org.springframework.context.annotation.Lazy
    private com.hotclick.service.telegram.TelegramCompradorAvisos telegramCompradorAvisos;
    @Autowired(required = false) private PostHogCaptureService postHogCaptureService;
    @Autowired(required = false) private com.hotclick.service.TelegramNotificacionClienteService telegramNegocio;
    /** Correo «tu dinero fue liberado» al negocio (apagado por defecto). Opcional: algunas pruebas no lo cablean. */
    @Autowired(required = false) private com.hotclick.service.email.EntregaCorreoAviso entregaCorreoAviso;
    @Autowired(required = false) private com.hotclick.service.analytics.MetaConversionApiService metaConversionApiService;
    @Autowired(required = false) private com.hotclick.service.analytics.Ga4MeasurementProtocolService ga4MeasurementProtocolService;

    public void onPedidoCreado(Pedido pedido, String provider) {
        if (pedido == null) return;
        webhookDispatcher.dispatch(pedido.getEmpresaId(), "pedido.creado", Map.of(
            "numeroPedido", pedido.getNumeroPedido(),
            "total",        pedido.getTotalPedido(),
            "metodoPago",   provider,
            "metodoEnvio",  pedido.getMetodoEnvio()
        ));
    }

    public void onPedidoConfirmado(Pedido pedido, Pago pago) {
        if (pedido == null || pago == null) return;
        // QA-B02-5: la billetera se acredita en la misma transacción que confirma el pago, antes de
        // avisar a nadie. Si falla, se revierte todo (pedido, Pago, stock) y no sale ningún aviso.
        // Decisión del dueño 2026-12-14: las ventas de la tienda en línea se acreditan al NEGOCIO cuando el pedido
        // se entrega (onPedidoEntregado), no al pagar; así un pedido que no se entrega no deja dinero liberado.
        if (!esperarEntregaParaAcreditar(pedido)) aggregatorService.acreditarVentaEnTransaccion(pedido);
        touchUsuarioFinalForAsync(pedido);
        // Los avisos salen recién cuando el cobro hizo COMMIT: si la transacción se revierte
        // (stock, cupón…), el comprador no recibe un "pedido confirmado" falso.
        // Los datos del webhook se leen acá, donde pedido y pago ya se validaron no nulos.
        Map<String, Object> datos = new java.util.HashMap<>(); // admite null, a diferencia de Map.of
        datos.put("numeroPedido", pedido.getNumeroPedido());
        datos.put("total",        pedido.getTotalPedido());
        datos.put("proveedor",    pago.getProveedor());
        Long empresaId = pedido.getEmpresaId();
        despuesDelCommit(() -> avisarPedidoPagado(pedido, pago, empresaId, datos));
    }

    /** Acredita al negocio la venta de un pedido que acaba de pasar a ENTREGADO (idempotente). */
    public void onPedidoEntregado(Pedido pedido) {
        if (pedido == null) return;
        // El efectivo/contra entrega se acredita al confirmarlo el admin, no al entregar.
        if (AggregatorService.esCobroEnEfectivo(pedido)) return;
        // Envío propio (dueño 2026-12-16): el negocio marcar «entregado» no libera el dinero; lo libera el comprador
        // al confirmar que recibió (onCompradorConfirmoRecibido).
        if (com.hotclick.service.envio.EnvioPropio.esEntregaPropia(pedido)) return;
        aggregatorService.acreditarVentaEnTransaccion(pedido);
        aggregatorService.acreditarAjusteEnvioPropio(pedido); // envío propio con comisión retenida por ONVO
    }

    /** Marca la confirmación del comprador en cada paquete pendiente del grupo y libera lo retenido. */
    public void confirmarRecibidoGrupo(java.util.List<Pedido> pendientes) {
        java.time.LocalDateTime ahora = java.time.LocalDateTime.now();
        for (Pedido p : pendientes) {
            p.setRecibidoConfirmadoEn(ahora);
            onCompradorConfirmoRecibido(p);
        }
    }

    /**
     * El comprador confirmó que recibió un pedido de envío propio ya entregado: se acredita la venta y el ajuste por
     * la comisión sobre el envío. Idempotente (el ledger ignora lo ya acreditado).
     */
    public void onCompradorConfirmoRecibido(Pedido pedido) {
        if (pedido == null || !com.hotclick.service.envio.EnvioPropio.esEntregaPropia(pedido)) return;
        if (AggregatorService.esCobroEnEfectivo(pedido)) return;
        long venta = aggregatorService.acreditarVentaEnTransaccion(pedido);
        long ajuste = aggregatorService.acreditarAjusteEnvioPropio(pedido);
        // G11: el correo «tu dinero fue liberado» solo sale si esta confirmación acreditó la venta (sale tras el commit).
        if (venta > 0 && entregaCorreoAviso != null) entregaCorreoAviso.dineroLiberado(pedido, venta + ajuste);
    }

    /** true si la venta debe esperar a la entrega: pedido web con envío o retiro que todavía no está entregado. */
    static boolean esperarEntregaParaAcreditar(Pedido pedido) {
        // Efectivo/contra entrega: el propio AggregatorService decide (no acredita, o acredita al confirmar el admin).
        if (pedido == null || AggregatorService.esCobroEnEfectivo(pedido)) return false;
        if ("POS".equalsIgnoreCase(pedido.getOrigen())) return false;
        String estado = pedido.getEstadoPedido();
        if (Constants.PEDIDO_ENTREGADO.equals(estado) || Constants.PEDIDO_COMPLETADO.equals(estado)) return false;
        return pedido.getMetodoEnvio() != null && !pedido.getMetodoEnvio().isBlank();
    }

    private void avisarPedidoPagado(Pedido pedido, Pago pago, Long empresaId, Map<String, Object> datos) {
        ventaAvisoService.avisarVentaConfirmada(pedido);
        webhookDispatcher.dispatch(empresaId, "pedido.pagado", datos);
        capturarPedidoPagado(pedido, pago);
        // Pedido iniciado por el bot de Telegram del comprador: avisa al comprador (y su QR de retiro) y al bot del negocio.
        if (telegramCompradorAvisos != null) telegramCompradorAvisos.alPagar(pedido.getId());
        avisarVentaWebAlNegocio(pedido, pago, empresaId);
        log.info("Pedido {} confirmado PAGADO via {}", datos.get("numeroPedido"), datos.get("proveedor"));
    }

    /**
     * Venta de la tienda en línea al Telegram del negocio dueño del pedido. Caja y manual ya avisaron al crearse;
     * los pedidos del bot del comprador los avisa {@code alPagar}. Una sola vez: solo llega quien ganó la confirmación.
     */
    private void avisarVentaWebAlNegocio(Pedido pedido, Pago pago, Long empresaId) {
        if (telegramNegocio == null || !OrigenPedido.ONLINE.codigo().equals(pedido.getOrigen())) return;
        if (telegramCompradorAvisos != null && telegramCompradorAvisos.esPedidoDelBot(pedido)) return;
        String cliente = pedido.getClienteNombre();
        if (cliente == null && pedido.getUsuarioFinal() != null) cliente = pedido.getUsuarioFinal().getNombre();
        telegramNegocio.notificarVenta(empresaId, pedido.getNumeroPedido(), pedido.getTotalPedido(),
            pago.getProveedor(), cliente != null ? cliente : "Invitado", pedido.getOrigen());
    }

    /** Corre la acción después del COMMIT de la transacción actual; sin transacción, en el momento. */
    private static void despuesDelCommit(Runnable accion) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            accion.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    accion.run();
                } catch (RuntimeException e) {
                    log.error("[pago] Avisos post-commit fallaron: {}", e.getMessage(), e);
                }
            }
        });
    }

    private void capturarPedidoPagado(Pedido pedido, Pago pago) {
        if (postHogCaptureService != null) {
            postHogCaptureService.capturarPedidoPagado(pedido, pago);
        }
        if (metaConversionApiService != null) {
            metaConversionApiService.enviarPurchase(pedido);
        }
        if (ga4MeasurementProtocolService != null) {
            ga4MeasurementProtocolService.enviarPurchase(pedido);
        }
    }

    /**
     * MED-2: cobro sin stock (sobreventa). Avisa a la plataforma (admin IT) después del COMMIT para que
     * gestione el reembolso; la cola está en {@code GET /api/admin/pagos?estadoPago=REEMBOLSO_PENDIENTE}.
     * Sin PII: solo id de pago, números de pedido, monto y proveedor.
     */
    public void onSobreventa(Pago pago, String numerosPedidos) {
        if (pago == null) return;
        Long pagoId = pago.getId();
        Integer monto = pago.getMonto();
        String proveedor = pago.getProveedor();
        despuesDelCommit(() -> notificacionEmailService.enviarAlertaSobreventaAAdminIT(
            pagoId, numerosPedidos, monto, proveedor));
    }

    public void onPagoFallido(Pedido pedido, String motivo) {
        if (pedido == null) return;
        touchUsuarioFinalForAsync(pedido);
        notificacionEmailService.enviarPagoFallido(pedido, motivo);
    }

    /** El comprador canceló su propio pedido sin cobro: correo «Cancelaste tu pedido», no el de pago fallido. */
    public void onPedidoCanceladoPorComprador(Pedido pedido) {
        if (pedido == null) return;
        touchUsuarioFinalForAsync(pedido);
        notificacionEmailService.enviarPedidoCanceladoPorComprador(pedido);
    }

    /**
     * Inicializar proxy LAZY de usuarioFinal dentro de la TX para que el @Async
     * thread no encuentre el proxy sin sesión → LazyInitializationException.
     */
    public void touchUsuarioFinalForAsync(Pedido pedido) {
        if (pedido == null || pedido.getUsuarioFinal() == null) {
            return;
        }
        pedido.getUsuarioFinal().getCorreo(); // touch dentro de la transacción
    }
}
