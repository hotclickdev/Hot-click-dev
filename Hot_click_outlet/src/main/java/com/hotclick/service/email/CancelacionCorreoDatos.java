package com.hotclick.service.email;

import com.hotclick.model.Pedido;

/**
 * Datos de los correos de pedido cancelado por la tienda o por HotClick, copiados dentro de la transacción que canceló
 * el pedido. Solo textos: el correo se arma y se envía después del commit, en otro hilo.
 *
 * <p>El correo al negocio no usa nombre, correo ni token del comprador; por eso esos campos solo los lee el builder del
 * comprador. {@code motivo} es la nota opcional que escribió quien canceló.
 *
 * @param conCobro true si el pedido ya estaba pagado al cancelarlo (hay un reembolso que gestionar aparte)
 */
public record CancelacionCorreoDatos(
        Long pedidoId,
        String numeroPedido,
        String nombreComprador,
        String correoComprador,
        String tokenSeguimiento,
        String tienda,
        String correoNegocio,
        Integer monto,
        Quien canceladoPor,
        String motivo,
        boolean conCobro,
        boolean esPrueba) {

    /** Quién canceló: el negocio dueño del pedido o la plataforma. El comprador que cancela tiene su propio correo. */
    public enum Quien { TIENDA, HOTCLICK }

    /** Copia los datos necesarios. Llamar dentro de la transacción (toca usuario y empresa LAZY). */
    public static CancelacionCorreoDatos de(Pedido pedido, Quien quien, String motivo, boolean conCobro) {
        var cliente = pedido.getUsuarioFinal();
        var empresa = pedido.getEmpresa();
        return new CancelacionCorreoDatos(
            pedido.getId(),
            pedido.getNumeroPedido(),
            cliente != null ? EntregaCorreoDatos.primerNombre(cliente.getNombre()) : "",
            cliente != null ? cliente.getCorreo() : null,
            pedido.getTokenSeguimiento(),
            empresa != null ? EntregaCorreoDatos.nombreDe(empresa.getNombreComercial(), empresa.getNombreEmpresa()) : "",
            empresa != null ? empresa.getCorreoEmpresa() : null,
            pedido.getTotalPedido(),
            quien,
            motivo == null || motivo.isBlank() ? null : motivo.trim(),
            conCobro,
            pedido.isEsPrueba());
    }
}
