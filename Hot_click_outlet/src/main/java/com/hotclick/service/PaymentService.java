package com.hotclick.service;

import java.util.List;
import com.hotclick.service.payment.CheckoutValidator;
import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.dto.PaymentCheckoutResponse;
import com.hotclick.dto.PaymentStatusResponse;
import com.hotclick.model.*;
import com.hotclick.payment.PaymentProviderFactory;
import com.hotclick.payment.PaymentSession;
import com.hotclick.repository.*;
import com.hotclick.exception.IntegracionExternaException;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.service.payment.*;
import com.hotclick.service.pos.PosQrVentaService;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Servicio central de pagos.
 *
 * Flujo de stock:
 *   checkout()        → reserva stockReservado (SELECT FOR UPDATE)
 *   confirmarPedido() → descuenta stockActual + libera stockReservado
 *   liberarReservas() → solo libera stockReservado (pago cancelado/fallido/expirado)
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    @Autowired private PaymentProviderFactory           providerFactory;
    @Autowired private PedidoRepository                 pedidoRepository;
    @Autowired private PagoRepository                 pagoRepository;
    @Autowired private ApplicationEventPublisher        eventPublisher;

    @Autowired private CheckoutValidator                checkoutValidator;
    @Autowired private GuestUserResolver                guestUserResolver;
    @Autowired private StockReservationService          stockReservationService;
    @Autowired private CheckoutGrupoFactory             checkoutGrupoFactory;
    @Autowired private PedidoGrupoService               pedidoGrupoService;
    @Autowired private PaymentRecordFactory             paymentRecordFactory;
    @Autowired private PaymentStatusAssembler           paymentStatusAssembler;
    @Autowired private PaymentNotificationsFacade       paymentNotificationsFacade;
    @Autowired private PaymentOrderConfirmationService  orderConfirmationService;
    @Autowired private PaymentFailureHandler            paymentFailureHandler;
    @Autowired private PaymentUserCancellationService   userCancellationService;
    @Autowired private PosQrVentaService                posQrVentaService;
    @Autowired private GuestCancelTokenService          guestCancelTokenService;
    @Autowired private com.hotclick.service.payment.ReservaAntiBotService reservaAntiBot;
    @Autowired private com.hotclick.service.analytics.AtribucionPedidoService atribucionPedidoService;

    /**
     * CONC-01: tope de compras simultáneas con la pasarela y de espera de locks (ver {@link CheckoutContencion}).
     * OBLIGATORIO en Spring: es quien abre la transacción del checkout (este método ya no lleva {@code @Transactional}),
     * así que sin el bean la aplicación no arranca en vez de comprar sin transacción.
     */
    @Autowired private CheckoutContencion contencion;

    /**
     * Compra con tarjeta (ONVO). Una sola transacción, como siempre; la abre {@link CheckoutContencion} para tomar
     * antes el cupo con la pasarela y fijar el tope de espera de locks. La rama {@code contencion == null} solo la
     * recorren las pruebas unitarias que arman el servicio a mano con repositorios simulados (sin base de datos): en
     * Spring el campo es obligatorio y nunca es null.
     */
    public PaymentCheckoutResponse checkout(PaymentCheckoutRequest req, String correoUsuario) {
        if (contencion == null) return iniciarCheckout(req, correoUsuario);
        return contencion.ejecutar(true, () -> iniciarCheckout(req, correoUsuario));
    }

    private PaymentCheckoutResponse iniciarCheckout(PaymentCheckoutRequest req, String correoUsuario) {
        checkoutValidator.validateCartNotEmpty(req);
        CheckoutValidator.exigirDireccionSiHayEnvio(req);

        String provider = checkoutValidator.resolveProvider(req, providerFactory);
        String emailEfectivo = checkoutValidator.resolveEffectiveEmail(correoUsuario, req);
        Usuario usuario = guestUserResolver.resolve(emailEfectivo, req.getGuestPhone());
        if (!esInvitado(correoUsuario)) {
            req.setGuestName(null);
            req.setGuestPhone(usuario.getTelefono()); // con sesión, el contacto del pedido es el de la cuenta
        } else if (req.getGuestName() == null) req.setGuestName("Invitado");

        Bodega bodegaDefault = checkoutValidator.resolverBodegaDefault(req.getBodegaId());

        StockReservationResult reservation = stockReservationService.reserveForCheckout(req.getItems());
        CheckoutGrupoFactory.Grupo grupo = checkoutGrupoFactory.crear(
            req, reservation, bodegaDefault, provider, usuario, Constants.PEDIDO_PENDIENTE);
        Pedido principal = grupo.principal();
        atribucionPedidoService.guardarSiPresente(principal, req.getAtribucion());
        posQrVentaService.vincularPedidoTienda(req.getPosQrToken(), principal.getId());

        PaymentSession session;
        try {
            session = providerFactory.get(provider)
                .crearSesion(CheckoutGrupoFactory.paraCobro(principal, grupo.totalCobro(), grupo.pedidos()), usuario);
        } catch (RuntimeException e) {
            liberarGrupoTrasFalloDeSesion(grupo.pedidos(), e);
            throw e;
        } catch (Exception e) {
            IntegracionExternaException ie = new IntegracionExternaException(provider,
                IntegracionExternaException.Tipo.IO_ERROR, "Error iniciando sesión de pago: " + e.getMessage(), e);
            liberarGrupoTrasFalloDeSesion(grupo.pedidos(), ie);
            throw ie;
        }

        Pago pago = paymentRecordFactory.createAndPersist(session, principal, usuario, provider, grupo.totalCobro());
        reservaAntiBot.registrar(usuario, esInvitado(correoUsuario), req, grupo.pedidos(), pago);

        log.info("Checkout iniciado: provider={} pedido={} paquetes={} total={}",
            provider, principal.getNumeroPedido(), grupo.subpedidos().size(), grupo.totalCobro());

        grupo.pedidos().forEach(p -> paymentNotificationsFacade.onPedidoCreado(p, provider));

        if (session.modoEmbebido()) {
            return conCancelToken(PaymentCheckoutResponse.embebido(
                principal.getId(), principal.getNumeroPedido(),
                session.redirectUrl(), Constants.PAGO_PENDIENTE, grupo.totalCobro(), provider,
                session.sdkToken(), session.externalId()), grupo);
        }
        return conCancelToken(new PaymentCheckoutResponse(
            principal.getId(), principal.getNumeroPedido(),
            session.redirectUrl(), Constants.PAGO_PENDIENTE, grupo.totalCobro(), provider), grupo);
    }

    private static boolean esInvitado(String correoUsuario) {
        return correoUsuario == null || "anonymousUser".equals(correoUsuario);
    }

    private PaymentCheckoutResponse conCancelToken(PaymentCheckoutResponse response, CheckoutGrupoFactory.Grupo grupo) {
        response.setCancelToken(guestCancelTokenService.emitir(response.getNumeroPedido()));
        response.setPaquetes(CheckoutGrupoFactory.resumen(grupo.pedidos()));
        return response;
    }

    @Transactional
    public PaymentOrderConfirmationService.Resultado confirmarPedido(Pago pago) {
        return orderConfirmationService.confirmarPedido(pago, this, eventPublisher);
    }

    /** F1: consume la reserva de un pedido de tienda cobrado a mano sin Pago previo (idempotente). */
    public void consumirReservaPagoManual(Pedido pedido) {
        orderConfirmationService.consumirReservaPagoManual(pedido, this, eventPublisher);
    }

    /** Chequeo de sobreventa para un pago manual registrado sin Pago previo (no confirma). */
    public void acreditarContraEntregaConfirmada(com.hotclick.model.Pedido pedido, Pago pago) {
        orderConfirmationService.acreditarContraEntregaConfirmada(pedido, pago);
    }

    public boolean revisarSobreventa(Pago pago) {
        return orderConfirmationService.revisarSobreventa(pago);
    }

    /**
     * fix2: libera la reserva de UN pedido por el camino seguro (pedido FOR UPDATE → un lock de productos ordenado,
     * sin catch por línea). Sin llamadores en main; se conserva por compatibilidad.
     */
    @Transactional
    public void liberarReservas(Pedido pedido) {
        if (pedido == null) return;
        liberarBloqueando(List.of(pedido));
    }

    /**
     * fix2: el Pago todavía no existe (o ya no importa): bloquea los pedidos FOR UPDATE ORDER BY id y libera las
     * reservas de todos en un solo lock de productos. Sin catch: un fallo revierte la transacción del llamador.
     */
    private void liberarBloqueando(List<Pedido> pedidos) {
        List<Pedido> bloqueados = pedidoGrupoService.bloquearPedidos(pedidos);
        stockReservationService.liberarReservasDeGrupoBloqueado(
            bloqueados.stream().filter(p -> p.getStockReservadoEn() != null).toList());
    }

    /** El fallo de la sesión de pago es el error que se informa; si liberar también falla, queda como suprimido. */
    private void liberarGrupoTrasFalloDeSesion(List<Pedido> pedidos, Exception causa) {
        try {
            liberarBloqueando(pedidos);
        } catch (RuntimeException liberacion) {
            causa.addSuppressed(liberacion);
        }
    }

    // fix2: la cancelación pendiente guarda la intención; el wrapper no la revierte (mismo noRollbackFor que el servicio).
    @Transactional(noRollbackFor = com.hotclick.service.payment.CancelacionPendienteOnvoException.class)
    public void cancelarPorUsuario(String numeroPedido, String correoUsuario) {
        userCancellationService.cancelarPorUsuario(numeroPedido, correoUsuario);
    }

    @Transactional(readOnly = true)
    public PaymentStatusResponse consultarEstado(String numeroPedido) {
        Pedido pedido = pedidoRepository.findByNumeroPedido(numeroPedido)
            .orElseThrow(() -> RecursoNoEncontradoException.conDetalle("Pedido no encontrado", "pedido=" + RecursoNoEncontradoException.enmascarar(numeroPedido)));
        Pago pago = pedidoGrupoService.pagoDelGrupo(pedido)
            .orElseThrow(() -> RecursoNoEncontradoException.conDetalle("Pago no encontrado", "pago del pedido=" + RecursoNoEncontradoException.enmascarar(numeroPedido)));
        return buildStatusResponse(pago);
    }

    @Transactional
    public void marcarFallido(Pago pago, String motivo) {
        paymentFailureHandler.marcarFallido(pago, motivo);
    }

    @Transactional(noRollbackFor = com.hotclick.service.payment.CancelacionPendienteOnvoException.class)
    public void cancelarAnon(String numeroPedido, String cancelToken) {
        userCancellationService.cancelarAnon(numeroPedido, cancelToken);
    }

    public PaymentStatusResponse buildStatusResponse(Pago pago) {
        return paymentStatusAssembler.build(pago);
    }
}
