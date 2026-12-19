package com.hotclick.service.email;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Correo al comprador cuando Hacienda aceptó su factura o tiquete electrónico. Dice qué documento es, el número, el monto
 * y la fecha; el botón lleva al seguimiento del pedido. No adjunta nada ni muestra la clave numérica, y no promete un
 * archivo que el correo no trae.
 */
@Component
class FacturaEmailBuilder {

    @Autowired private EmailLayoutHelper layout;

    String asunto(FacturaCorreoDatos d) {
        return "Ya emitimos tu " + d.tipoDocumento() + " del pedido #" + d.numeroPedido();
    }

    String build(FacturaCorreoDatos d) {
        String numero = layout.esc(d.numeroPedido());
        String doc = layout.esc(d.tipoDocumento());
        String saludo = d.nombreComprador() == null || d.nombreComprador().isBlank() ? "Hola. " : "Hola, " + layout.esc(d.nombreComprador()) + ". ";
        String de = d.tienda() == null || d.tienda().isBlank() ? "" : " de " + layout.esc(d.tienda());
        StringBuilder filas = new StringBuilder();
        filas.append(layout.filaMonto("Pedido", "#" + numero, false));
        if (d.consecutivo() != null && !d.consecutivo().isBlank()) {
            filas.append(layout.filaMonto("Número de comprobante", layout.esc(d.consecutivo()), false));
        }
        if (d.fechaEmision() != null) {
            filas.append(layout.filaMonto("Fecha de emisión", layout.esc(CorreoFechas.larga(d.fechaEmision())), false));
        }
        filas.append(layout.filaMonto("Total", layout.esc(layout.monto(d.total())), true));
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_EXITO, "check", "Tu comprobante está emitido",
                "Pedido #" + numero + ". Hacienda ya lo aceptó.")
            + layout.abrirCuerpo()
            + layout.parrafo(saludo + "Hacienda aceptó tu " + doc + " de la compra" + de + ".")
            + layout.tablaMontos(filas.toString())
            + layout.parrafo(layout.esc("Guardá este correo como respaldo de tu compra. Si algún dato no está bien, "
                + "escribinos por WhatsApp con tu número de pedido."))
            + layout.cta(layout.urlSeguimiento(d.tokenSeguimiento()), "Ver mi pedido")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }
}
