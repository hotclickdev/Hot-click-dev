package com.hotclick.service.email;

import com.hotclick.service.email.ReembolsoCorreoDatos.Medio;
import com.hotclick.service.email.ReembolsoCorreoDatos.Motivo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Correos de reembolso: al comprador (confirmado, o SINPE en gestión manual) y al negocio (pedido reembolsado).
 * Voseo costarricense, como el resto de los correos. Todo texto que viene del comprador o del negocio se escapa.
 * Del comprador al negocio no viaja ningún dato personal, y al revés tampoco.
 */
@Component
class ReembolsoEmailBuilder {

    /** Los últimos 4 dígitos de la tarjeta todavía no se guardan: se usa este texto de respaldo. */
    static final String MEDIO_TARJETA = "La tarjeta con la que pagaste";
    static final String MEDIO_SINPE = "La cuenta de SINPE Móvil desde la que pagaste";
    static final String PLAZO = "El tiempo en que lo ves reflejado depende de tu banco; normalmente son unos días.";
    static final String AYUDA = "Si no lo ves reflejado, escribinos por WhatsApp con tu número de pedido.";

    @Autowired private EmailLayoutHelper layout;

    // ── Comprador: reembolso confirmado (G01 tarjeta, G03 SINPE) ────────────────

    String asuntoCompradorConfirmado(ReembolsoCorreoDatos d) {
        if (d.medio() == Medio.SINPE) {
            return "Ya te devolvimos tu pago por SINPE del pedido #" + d.numeroPedido();
        }
        return "Te devolvimos " + layout.monto(d.montoReembolsado()) + " de tu pedido #" + d.numeroPedido();
    }

    String buildCompradorConfirmado(ReembolsoCorreoDatos d) {
        String numero = layout.esc(d.numeroPedido());
        String monto = layout.esc(layout.monto(d.montoReembolsado()));
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append(layout.parrafo(saludo(d) + "Hicimos el reembolso de <strong>" + monto + "</strong> de tu pedido #" + numero + "."));
        cuerpo.append(layout.tablaMontos(
            layout.filaMonto("Pedido", "#" + numero, false)
          + layout.filaMonto("Medio", layout.esc(medioTexto(d.medio())), false)
          + layout.filaMonto("Monto devuelto", monto, true)));
        if (d.esParcial()) {
            cuerpo.append(layout.parrafo("Es un reembolso parcial: de " + layout.esc(layout.monto(d.montoPagado()))
                + " que pagaste, te devolvemos " + monto + "."));
        }
        cuerpo.append(layout.parrafo(motivoTexto(d.motivo())));
        cuerpo.append(layout.parrafo(layout.esc(PLAZO)));
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_EXITO, "check", "Te devolvimos tu dinero",
                "Reembolso de " + monto + " del pedido #" + numero + ".")
            + layout.abrirCuerpo()
            + cuerpo
            + layout.cta(layout.urlSeguimiento(d.tokenSeguimiento()), "Ver mi pedido")
            + layout.notaPequena(layout.esc(AYUDA))
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    // ── Comprador: SINPE manual en gestión (G02) ────────────────────────────────

    String asuntoCompradorSinpeEnProceso(ReembolsoCorreoDatos d) {
        return "Estamos gestionando tu reembolso del pedido #" + d.numeroPedido();
    }

    String buildCompradorSinpeEnProceso(ReembolsoCorreoDatos d) {
        String numero = layout.esc(d.numeroPedido());
        String monto = layout.esc(layout.monto(d.montoReembolsado()));
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append(layout.parrafo(saludo(d) + "Ya pedimos el reembolso de <strong>" + monto + "</strong> de tu pedido #" + numero + "."));
        cuerpo.append(layout.parrafo("Como pagaste por SINPE Móvil, la devolución la hace ONVO a mano, a la cuenta desde la que pagaste. "
            + "Te escribimos de nuevo apenas esté lista."));
        cuerpo.append(layout.parrafo(layout.esc(PLAZO)));
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_INFO, "caja-azul", "Estamos gestionando tu reembolso",
                "Pedido #" + numero + " · " + monto)
            + layout.abrirCuerpo()
            + cuerpo
            + layout.cta(layout.urlSeguimiento(d.tokenSeguimiento()), "Ver mi pedido")
            + layout.notaPequena(layout.esc(AYUDA))
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    // ── Negocio: pedido reembolsado (G04) ───────────────────────────────────────

    String asuntoNegocio(ReembolsoCorreoDatos d) {
        return "Se reembolsó el pedido #" + d.numeroPedido() + " al comprador";
    }

    String buildNegocio(ReembolsoCorreoDatos d) {
        String numero = layout.esc(d.numeroPedido());
        String monto = layout.esc(layout.monto(d.montoReembolsado()));
        String saludo = d.tienda() == null || d.tienda().isBlank() ? "Hola. " : "Hola, " + layout.esc(d.tienda()) + ". ";
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append(layout.parrafo(saludo + "El pedido #" + numero + " se reembolsó por <strong>" + monto + "</strong> al comprador."));
        cuerpo.append(layout.parrafo(efectoEnSaldo(d)));
        cuerpo.append(layout.parrafo("Si correspondía, repusimos las unidades a tu inventario. No tenés que hacer nada: "
            + "el detalle queda en Mi dinero."));
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_AVISO, "caja", "Pedido reembolsado",
                "El pedido #" + numero + " se devolvió al comprador.")
            + layout.abrirCuerpo()
            + cuerpo
            + layout.cta(layout.urlSitio("/admin"), "Ver Mi dinero")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    /** Lo que pasa con el saldo: solo se promete lo que el ledger realmente hizo en este reembolso. */
    private String efectoEnSaldo(ReembolsoCorreoDatos d) {
        if (d.ventaRevertida()) {
            return layout.esc("Revertimos de tu saldo lo que se te había acreditado por esa venta. "
                + "Si ese dinero ya se te había liquidado, se descuenta de tu próxima liquidación.");
        }
        return layout.esc("Esa venta todavía no se había acreditado a tu saldo, así que tu saldo no cambia.");
    }

    // ── Piezas compartidas ──────────────────────────────────────────────────────

    private String saludo(ReembolsoCorreoDatos d) {
        return d.nombreComprador() == null || d.nombreComprador().isBlank() ? "Hola. " : "Hola, " + layout.esc(d.nombreComprador()) + ". ";
    }

    private static String medioTexto(Medio medio) {
        return medio == Medio.SINPE ? MEDIO_SINPE : MEDIO_TARJETA;
    }

    private String motivoTexto(Motivo motivo) {
        if (motivo == Motivo.SOBREVENTA) {
            return layout.esc("Lamentamos lo ocurrido: el producto se agotó justo antes de confirmar tu pedido. "
                + "Si vuelve a estar disponible, podés comprarlo de nuevo cuando quieras.");
        }
        if (motivo == Motivo.CANCELACION) {
            return layout.esc("Tu pedido quedó cancelado y no se te va a cobrar nada más.");
        }
        return layout.esc("Este reembolso lo gestionamos a pedido de la tienda o de HotClick. Tu pedido quedó cancelado.");
    }
}
