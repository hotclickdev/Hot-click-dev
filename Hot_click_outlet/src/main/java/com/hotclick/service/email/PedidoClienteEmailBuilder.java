package com.hotclick.service.email;

import com.hotclick.dto.CarritoAbandonadoRequestDTO;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Fachada de templates de email transaccional al cliente (pedidos y carrito).
 * Extraído bit-idéntico de PedidoEmailBuilder — no cambia comportamiento.
 */
@Component
class PedidoClienteEmailBuilder {

    @Autowired private ConfirmacionPedidoEmailBuilder confirmacion;
    @Autowired private NotificacionGuiaEmailBuilder   guia;
    @Autowired private SeguimientoEstadoEmailBuilder  seguimiento;
    @Autowired private PagoFallidoEmailBuilder        pagoFallido;
    @Autowired private PedidoCanceladoEmailBuilder    cancelado;
    @Autowired private RecuperacionCarritoEmailBuilder carrito;

    String buildConfirmacionPedido(Pedido pedido, Usuario cliente) {
        return confirmacion.buildConfirmacionPedido(pedido, cliente);
    }

    String buildPedidoRecibido(Pedido pedido, Usuario cliente) {
        return confirmacion.buildPedidoRecibido(pedido, cliente);
    }

    String buildNotificacionGuia(Pedido pedido, Usuario cliente) {
        return guia.buildNotificacionGuia(pedido, cliente);
    }

    String buildSeguimientoEstado(Pedido pedido, Usuario cliente, String nota) {
        return seguimiento.buildSeguimientoEstado(pedido, cliente, nota);
    }

    String buildPagoFallido(Pedido pedido, Usuario cliente, String motivo) {
        return pagoFallido.buildPagoFallido(pedido, cliente, motivo);
    }

    String buildCanceladoPorComprador(Pedido pedido, Usuario cliente) {
        return cancelado.buildCanceladoPorComprador(pedido, cliente);
    }

    String buildRecuperacionCarrito(
            String tokenRecuperacion,
            List<CarritoAbandonadoRequestDTO.CartItemDTO> items,
            String appUrl) {
        return carrito.buildRecuperacionCarrito(tokenRecuperacion, items, appUrl);
    }

    String asuntoConfirmacion(Pedido pedido) { return confirmacion.asunto(pedido); }

    String asuntoGuia(Pedido pedido) { return guia.asunto(pedido); }

    String asuntoSeguimiento(Pedido pedido) { return seguimiento.asunto(pedido); }

    String asuntoPagoFallido(Pedido pedido) { return pagoFallido.asunto(pedido); }

    String asuntoCanceladoPorComprador(Pedido pedido) { return cancelado.asunto(pedido); }

    String asuntoRecuperacionCarrito() { return RecuperacionCarritoEmailBuilder.ASUNTO; }
}
