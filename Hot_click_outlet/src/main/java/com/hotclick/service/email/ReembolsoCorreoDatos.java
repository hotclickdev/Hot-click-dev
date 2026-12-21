package com.hotclick.service.email;

import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;

/**
 * Datos de un correo de reembolso, copiados dentro de la transacción del reembolso. Son solo textos y números, sin
 * entidades: el correo se arma y se envía después del commit, en otro hilo, donde un proxy LAZY ya no tendría sesión.
 *
 * <p>{@code tienda} y {@code correoNegocio} son del negocio dueño del pedido; el correo al negocio nunca lleva el
 * nombre ni el correo del comprador.
 */
public record ReembolsoCorreoDatos(
        Long pagoId,
        String numeroPedido,
        String nombreComprador,
        String correoComprador,
        String tokenSeguimiento,
        String tienda,
        String correoNegocio,
        int montoReembolsado,
        int montoPagado,
        Medio medio,
        Motivo motivo,
        boolean ventaRevertida,
        boolean esPrueba) {

    /** Medio con el que se pagó (y por el que vuelve el dinero). Los últimos 4 de la tarjeta no se guardan. */
    public enum Medio { TARJETA, SINPE }

    /** Por qué se reembolsa: pedido cancelado, producto sin stock al cobrar, o cualquier otro caso (lo pidió la tienda o HotClick). */
    public enum Motivo { CANCELACION, SOBREVENTA, OTRO }

    /** Reembolso parcial: se devuelve menos de lo que se pagó. */
    public boolean esParcial() {
        return montoPagado > 0 && montoReembolsado < montoPagado;
    }

    /**
     * Copia los datos necesarios. Llamar dentro de la transacción (toca usuario y empresa LAZY).
     *
     * @param ventaRevertida true si en esta misma transacción se revirtió el crédito de la venta en el saldo del negocio
     */
    public static ReembolsoCorreoDatos de(Pedido pedido, Pago pago, Medio medio, Motivo motivo, boolean ventaRevertida) {
        return de(pedido, pago, medio, motivo, ventaRevertida, null);
    }

    /**
     * @param montoDevuelto lo devuelto por ESTE pedido (reembolso por paquete de una compra con varios negocios);
     *                      null = lo que dice el pago (reembolso del cobro completo)
     */
    public static ReembolsoCorreoDatos de(Pedido pedido, Pago pago, Medio medio, Motivo motivo, boolean ventaRevertida,
                                          Integer montoDevuelto) {
        var cliente = pedido.getUsuarioFinal();
        var empresa = pedido.getEmpresa();
        int pagado = pago.getMonto() != null ? pago.getMonto() : 0;
        int devuelto = pago.getMontoReembolsado() != null ? pago.getMontoReembolsado() : pagado;
        if (montoDevuelto != null) devuelto = montoDevuelto;
        return new ReembolsoCorreoDatos(
            pago.getId(),
            pedido.getNumeroPedido(),
            cliente != null ? primerNombre(cliente.getNombre()) : "",
            cliente != null ? cliente.getCorreo() : null,
            pedido.getTokenSeguimiento(),
            empresa != null ? nombreDe(empresa.getNombreComercial(), empresa.getNombreEmpresa()) : "",
            empresa != null ? empresa.getCorreoEmpresa() : null,
            devuelto,
            pagado,
            medio,
            motivo,
            ventaRevertida,
            pedido.isEsPrueba());
    }

    private static String nombreDe(String comercial, String legal) {
        if (comercial != null && !comercial.isBlank()) return comercial.trim();
        return legal == null ? "" : legal.trim();
    }

    static String primerNombre(String nombre) {
        if (nombre == null || nombre.isBlank()) return "";
        return nombre.trim().split("\\s+")[0];
    }
}
