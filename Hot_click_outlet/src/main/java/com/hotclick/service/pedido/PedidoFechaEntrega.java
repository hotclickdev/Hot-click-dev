package com.hotclick.service.pedido;

import com.hotclick.model.Pedido;
import com.hotclick.utils.Constants;

import java.time.LocalDate;

/**
 * Único punto que registra {@code fecha_entrega_real}: se llama en cada lugar donde un pedido queda ENTREGADO
 * (cambio de estado, alta manual, venta y QR de caja). Solo escribe si la fecha está vacía, así un reintento o un
 * pedido viejo que vuelve a guardarse no corre la fecha.
 */
public final class PedidoFechaEntrega {

    private PedidoFechaEntrega() {}

    public static void registrarSiEntregado(Pedido pedido) {
        registrarSiEntregado(pedido, LocalDate.now(Constants.ZONA_CR));
    }

    static void registrarSiEntregado(Pedido pedido, LocalDate hoy) {
        if (pedido != null && Constants.PEDIDO_ENTREGADO.equals(pedido.getEstadoPedido())
                && pedido.getFechaEntregaReal() == null) {
            pedido.setFechaEntregaReal(hoy);
        }
    }
}
