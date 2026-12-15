package com.hotclick.service.pedido;

import com.hotclick.model.Pedido;
import com.hotclick.utils.Constants;

import java.time.LocalDate;

/**
 * Único punto que registra {@code fecha_entrega_real}: se llama en cada lugar donde un pedido queda ENTREGADO
 * (cambio de estado, alta manual, venta y QR de caja). Solo escribe si la fecha está vacía, así un reintento o un
 * pedido viejo que vuelve a guardarse no corre la fecha.
 * <p>S-050: COMPLETADO también cierra la entrega (ENVIADO → COMPLETADO sin pasar por ENTREGADO, igual que
 * {@code PedidoService.cierraEntrega}); sin fecha, la garantía contaba desde la fecha del pedido.
 */
public final class PedidoFechaEntrega {

    private PedidoFechaEntrega() {}

    public static void registrarSiEntregado(Pedido pedido) {
        registrarSiEntregado(pedido, LocalDate.now(Constants.ZONA_CR));
    }

    static void registrarSiEntregado(Pedido pedido, LocalDate hoy) {
        if (pedido != null && cierraEntrega(pedido.getEstadoPedido()) && pedido.getFechaEntregaReal() == null) {
            pedido.setFechaEntregaReal(hoy);
        }
    }

    private static boolean cierraEntrega(String estado) {
        return Constants.PEDIDO_ENTREGADO.equals(estado) || Constants.PEDIDO_COMPLETADO.equals(estado);
    }
}
