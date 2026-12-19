package com.hotclick.service.email;

import com.hotclick.model.Pedido;
import com.hotclick.service.envio.EnvioPropio;

/**
 * Datos de un correo de entrega al comprador, copiados dentro de la transacción que marcó el pedido entregado. Son solo
 * textos, sin entidades: el correo se arma y se envía después del commit, en otro hilo.
 *
 * <p>{@code notaTienda} es la nota opcional que el negocio escribió al cambiar el estado: con el correo de entrega
 * encendido, va dentro de este correo en vez de salir en el seguimiento genérico (así no llegan dos correos).
 */
public record EntregaCorreoDatos(
        Long pedidoId,
        String numeroPedido,
        String nombreComprador,
        String correoComprador,
        String tokenSeguimiento,
        String tienda,
        boolean envioPropio,
        String notaTienda,
        boolean esPrueba) {

    /** Copia los datos necesarios. Llamar dentro de la transacción (toca usuario y empresa LAZY). */
    public static EntregaCorreoDatos de(Pedido pedido, String notaTienda) {
        var cliente = pedido.getUsuarioFinal();
        var empresa = pedido.getEmpresa();
        return new EntregaCorreoDatos(
            pedido.getId(),
            pedido.getNumeroPedido(),
            cliente != null ? primerNombre(cliente.getNombre()) : "",
            cliente != null ? cliente.getCorreo() : null,
            pedido.getTokenSeguimiento(),
            empresa != null ? nombreDe(empresa.getNombreComercial(), empresa.getNombreEmpresa()) : "",
            EnvioPropio.esEntregaPropia(pedido),
            notaTienda == null || notaTienda.isBlank() ? null : notaTienda.trim(),
            pedido.isEsPrueba());
    }

    static String nombreDe(String comercial, String legal) {
        if (comercial != null && !comercial.isBlank()) return comercial.trim();
        return legal == null ? "" : legal.trim();
    }

    static String primerNombre(String nombre) {
        if (nombre == null || nombre.isBlank()) return "";
        return nombre.trim().split("\\s+")[0];
    }
}
