package com.hotclick.service.reembolso;

import com.hotclick.model.Pedido;
import com.hotclick.service.fiscal.obligacion.ObligacionFacturaService;
import com.hotclick.service.wallet.WalletCreditService;

/**
 * Reversa del lado del negocio cuando un pedido se devuelve: la usan el reembolso del cobro completo
 * ({@link ReembolsoOnvoService}) y el reembolso por paquete ({@link ReembolsoPorPedidoService}), para que los dos
 * caminos hagan exactamente lo mismo.
 * <ol>
 *   <li>Anula la obligación de factura del pedido (V299) si el recargo todavía no se pagó. No lanza.</li>
 *   <li>Revierte el crédito de la venta en el saldo del negocio.</li>
 * </ol>
 * Las dos dependencias son opcionales (algunas pruebas no las cablean).
 */
final class ReversaVentaNegocio {

    static final String MOTIVO_REEMBOLSO = "REEMBOLSO";

    private ReversaVentaNegocio() {}

    /** @return true si esta llamada revirtió algo en el saldo del negocio (la venta ya estaba acreditada). */
    static boolean revertir(Pedido pedido, ObligacionFacturaService obligacionFactura, WalletCreditService walletCredit) {
        if (pedido == null) return false;
        if (obligacionFactura != null) obligacionFactura.anularPorPedido(pedido.getId(), MOTIVO_REEMBOLSO);
        return walletCredit != null && walletCredit.registrarDevolucion(pedido.getId());
    }
}
