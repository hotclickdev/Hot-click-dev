package com.hotclick.service.payment;

import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class PaymentFailureHandler {

    private static final Logger log = LoggerFactory.getLogger(PaymentFailureHandler.class);

    /**
     * Motivo con el que el comprador cancela su propio pedido. Cancelar a propósito no es un fallo de pago: al comprador
     * le llega «pedido cancelado», no «No pudimos procesar el pago… Intentar de nuevo».
     */
    public static final String MOTIVO_CANCELADO_POR_USUARIO = "Cancelado por el usuario";

    @Autowired private PagoRepository             pagoRepository;
    @Autowired private PedidoRepository           pedidoRepository;
    @Autowired private StockReservationService    stockReservationService;
    @Autowired private PaymentNotificationsFacade paymentNotificationsFacade;
    @Autowired private PedidoGrupoService         pedidoGrupoService;

    /**
     * El Pago puede llegar desconectado (p. ej. el barrido SINPE lo leyó fuera de transacción). Se relee por id
     * dentro de esta transacción para que pedido y grupo carguen con sesión; sin eso,
     * {@code bloquearGrupo(pago.getPedido())} daba LazyInitializationException y el pedido quedaba PENDIENTE con
     * el stock reservado. Si el Pago ya está gestionado, findById devuelve la misma instancia.
     */
    @Transactional
    public void marcarFallido(Pago pago, String motivo) {
        if (pago.getId() != null) pago = pagoRepository.findById(pago.getId()).orElse(pago);
        if (Constants.PAGO_CAPTURADO.equals(pago.getEstadoPago())) return; // ya confirmado, no revertir

        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
        // Un segundo aviso de fallo (webhook repetido, retorno + cleanup) no libera reservas otra vez.
        if (pagoRepository.marcarFallidoSiPendiente(pago.getId(), ahora) == 0) {
            log.info("Pago {} ya no está PENDIENTE; no se libera stock otra vez",
                pago.getPedido() != null ? pago.getPedido().getNumeroPedido() : pago.getId());
            return;
        }
        pago.setEstadoPago(Constants.PAGO_FALLIDO);
        pago.setFechaActualizacion(ahora);
        pagoRepository.save(pago);

        // fix2: orden Pago (UPDATE condicional) → pedidos del grupo FOR UPDATE ORDER BY id → productos en UN lock ordenado.
        List<Pedido> grupo = pedidoGrupoService.bloquearGrupo(pago.getPedido());
        stockReservationService.liberarReservasDeGrupoBloqueado(
            grupo.stream().filter(p -> p.getStockReservadoEn() != null).toList());
        for (Pedido pedido : grupo) {
            boolean pendiente = Constants.PEDIDO_PENDIENTE.equals(pedido.getEstadoPedido())
                || Constants.PEDIDO_PENDIENTE_COMPROBANTE.equals(pedido.getEstadoPedido())
                || Constants.PEDIDO_PENDIENTE_APROBACION.equals(pedido.getEstadoPedido());
            if (pendiente) {
                pedido.setEstadoPedido(Constants.PEDIDO_CANCELADO);
                pedidoRepository.save(pedido);
            }
            if (MOTIVO_CANCELADO_POR_USUARIO.equals(motivo)) {
                paymentNotificationsFacade.onPedidoCanceladoPorComprador(pedido);
            } else {
                paymentNotificationsFacade.onPagoFallido(pedido, motivo);
            }
        }
        log.info("Pago {} marcado FALLIDO: {}", pago.getPedido().getNumeroPedido(), motivo);
    }
}
