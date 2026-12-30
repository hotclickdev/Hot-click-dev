package com.hotclick.service.email;

import com.hotclick.model.Pedido;

/**
 * Datos del correo «tu dinero fue liberado» al negocio, copiados dentro de la transacción que acreditó la venta.
 * No lleva ningún dato del comprador: ni nombre, ni correo, ni token de seguimiento.
 *
 * @param montoLiberado neto que el ledger acreditó en esta misma confirmación (venta + ajuste por envío propio), en ₡
 */
public record LiberacionCorreoDatos(
        Long pedidoId,
        String numeroPedido,
        String tienda,
        String correoNegocio,
        long montoLiberado,
        boolean esPrueba) {

    /** Copia los datos necesarios. Llamar dentro de la transacción (toca la empresa LAZY). */
    public static LiberacionCorreoDatos de(Pedido pedido, long montoLiberado) {
        var empresa = pedido.getEmpresa();
        return new LiberacionCorreoDatos(
            pedido.getId(),
            pedido.getNumeroPedido(),
            empresa != null ? EntregaCorreoDatos.nombreDe(empresa.getNombreComercial(), empresa.getNombreEmpresa()) : "",
            empresa != null ? empresa.getCorreoEmpresa() : null,
            montoLiberado,
            pedido.isEsPrueba());
    }
}
