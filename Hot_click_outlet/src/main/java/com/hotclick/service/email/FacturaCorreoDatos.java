package com.hotclick.service.email;

import com.hotclick.model.ComprobanteFiscal;

import java.time.LocalDateTime;

/**
 * Datos del correo «tu comprobante electrónico fue emitido» al comprador, copiados dentro de la transacción que dejó
 * el comprobante en ACEPTADO por Hacienda. Solo textos y números; no lleva la clave numérica, rutas de XML ni datos
 * fiscales del comprador.
 */
public record FacturaCorreoDatos(
        Long comprobanteId,
        String numeroPedido,
        String nombreComprador,
        String correoComprador,
        String tokenSeguimiento,
        String tienda,
        String tipoDocumento,
        String consecutivo,
        Integer total,
        LocalDateTime fechaEmision,
        boolean esPrueba) {

    /** Copia los datos; null si el comprobante no es de un pedido (venta de punto de venta) o no es factura o tiquete. */
    public static FacturaCorreoDatos de(ComprobanteFiscal cf) {
        if (cf == null || cf.getPedido() == null) return null;
        String tipo = cf.getTipo();
        if (!ComprobanteFiscal.TIPO_FACTURA.equals(tipo) && !ComprobanteFiscal.TIPO_TIQUETE.equals(tipo)) return null;
        var pedido = cf.getPedido();
        var cliente = pedido.getUsuarioFinal();
        var empresa = cf.getEmpresa() != null ? cf.getEmpresa() : pedido.getEmpresa();
        return new FacturaCorreoDatos(
            cf.getId(),
            pedido.getNumeroPedido(),
            cliente != null ? EntregaCorreoDatos.primerNombre(cliente.getNombre()) : "",
            cliente != null ? cliente.getCorreo() : null,
            pedido.getTokenSeguimiento(),
            empresa != null ? EntregaCorreoDatos.nombreDe(empresa.getNombreComercial(), empresa.getNombreEmpresa()) : "",
            ComprobanteFiscal.TIPO_FACTURA.equals(tipo) ? "factura electrónica" : "tiquete electrónico",
            cf.getNumeroConsecutivo(),
            cf.getTotalFactura(),
            cf.getFechaEmision(),
            pedido.isEsPrueba());
    }
}
