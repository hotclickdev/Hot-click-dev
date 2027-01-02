package com.hotclick.dto;

import com.hotclick.model.Compra;
import com.hotclick.model.ComprobanteFiscal;
import com.hotclick.model.Pedido;

/**
 * Comprobante activo de una venta que cambió de estado después de emitirlo. Se arma dentro de la
 * transacción de lectura porque el pedido y la compra son LAZY.
 *
 * <p>En un comprobante de compra no viene pedido: hay que revisar los paquetes de esa compra.
 */
public record ComprobantePorRevisar(
    ComprobanteEmitido comprobante,
    Long pedidoId,
    String numeroPedido,
    String estadoPedido,
    Long compraId,
    String numeroCompra
) {
    public static ComprobantePorRevisar de(ComprobanteFiscal cf) {
        Pedido pedido = cf.getPedido();
        Compra compra = cf.getCompra();
        return new ComprobantePorRevisar(
            ComprobanteEmitido.de(cf),
            pedido != null ? pedido.getId() : null,
            pedido != null ? pedido.getNumeroPedido() : null,
            pedido != null ? pedido.getEstadoPedido() : null,
            compra != null ? compra.getId() : null,
            compra != null ? compra.getNumeroCompra() : null
        );
    }
}
