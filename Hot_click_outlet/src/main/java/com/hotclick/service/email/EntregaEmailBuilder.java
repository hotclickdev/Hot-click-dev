package com.hotclick.service.email;

import com.hotclick.service.garantia.GarantiaPlazo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Correos de entrega al comprador: pedido entregado (G08), envío propio «confirmá que lo recibiste» (G09) y su
 * recordatorio (G10). Voseo costarricense, un solo botón, todo texto de comprador o negocio escapado.
 *
 * <p>El botón de confirmar lleva a la página de seguimiento con token, donde el comprador confirma con un POST. Nunca
 * se confirma con un GET desde el correo: los lectores de correo abren los enlaces por su cuenta (prefetch) y eso
 * liberaría el dinero sin que el comprador lo decida.
 */
@Component
class EntregaEmailBuilder {

    static final String GARANTIA = "Tenés " + GarantiaPlazo.DIAS_GARANTIA_DEFAULT + " días de garantía desde la entrega.";
    static final String AYUDA = "Si algo no está bien, escribinos por WhatsApp con tu número de pedido y lo resolvemos.";
    static final String NO_CONFIRMES = "Si todavía no te llegó o algo salió mal, no lo confirmes: escribinos por WhatsApp con tu número de pedido.";
    static final String MENSAJE_TIENDA = "Mensaje de la tienda";

    @Autowired private EmailLayoutHelper layout;

    // ── G08: pedido entregado (envío normal o retiro) ───────────────────────────

    String asuntoEntregado(EntregaCorreoDatos d) {
        return "Tu pedido #" + d.numeroPedido() + " fue entregado";
    }

    String buildEntregado(EntregaCorreoDatos d) {
        String numero = layout.esc(d.numeroPedido());
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append(layout.parrafo(saludo(d) + "Tu pedido #" + numero + delaTienda(d) + " quedó marcado como entregado."));
        notaDeLaTienda(d, cuerpo);
        cuerpo.append(layout.parrafo(layout.esc(GARANTIA)));
        cuerpo.append(layout.parrafo(layout.esc(AYUDA)));
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_EXITO, "check", "Tu pedido fue entregado",
                "Pedido #" + numero + ". Gracias por comprar en HotClick.")
            + layout.abrirCuerpo()
            + cuerpo
            + layout.cta(layout.urlSeguimiento(d.tokenSeguimiento()), "Ver mi pedido")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    // ── G09: envío propio, «confirmá que lo recibiste» ──────────────────────────

    String asuntoConfirmarRecibido(EntregaCorreoDatos d) {
        return "¿Recibiste tu pedido #" + d.numeroPedido() + "? Confirmalo";
    }

    String buildConfirmarRecibido(EntregaCorreoDatos d) {
        String numero = layout.esc(d.numeroPedido());
        String tienda = tiendaOGenerico(d);
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append(layout.parrafo(saludo(d) + tienda + " marcó tu pedido #" + numero + " como entregado."));
        notaDeLaTienda(d, cuerpo);
        cuerpo.append(layout.parrafo("Si ya lo tenés en tus manos, confirmalo desde tu pedido: así " + tienda
            + " recibe el pago de tu compra."));
        cuerpo.append(layout.parrafo(layout.esc(NO_CONFIRMES)));
        cuerpo.append(layout.parrafo(layout.esc("Confirmar no afecta tu garantía: " + GARANTIA.toLowerCase(java.util.Locale.ROOT))));
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_INFO, "caja-azul", "¿Ya recibiste tu pedido?",
                "Pedido #" + numero + ". Confirmalo con un clic.")
            + layout.abrirCuerpo()
            + cuerpo
            + layout.cta(layout.urlSeguimiento(d.tokenSeguimiento()), "Confirmar que lo recibí")
            + layout.notaPequena(layout.esc("El botón abre tu pedido; ahí confirmás. Abrir el correo no confirma nada."))
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    // ── G10: recordatorio de confirmar ──────────────────────────────────────────

    String asuntoRecordatorio(EntregaCorreoDatos d) {
        return "Te recordamos confirmar tu pedido #" + d.numeroPedido();
    }

    String buildRecordatorio(EntregaCorreoDatos d) {
        String numero = layout.esc(d.numeroPedido());
        String tienda = tiendaOGenerico(d);
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append(layout.parrafo(saludo(d) + "Hace unos días " + tienda + " marcó como entregado tu pedido #" + numero
            + " y todavía no lo confirmaste."));
        cuerpo.append(layout.parrafo("Si ya lo recibiste, confirmalo para que " + tienda + " reciba su pago."));
        cuerpo.append(layout.parrafo(layout.esc(NO_CONFIRMES)));
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_AVISO, "caja", "¿Ya recibiste tu pedido?",
                "Pedido #" + numero + ". Falta tu confirmación.")
            + layout.abrirCuerpo()
            + cuerpo
            + layout.cta(layout.urlSeguimiento(d.tokenSeguimiento()), "Confirmar que lo recibí")
            + layout.notaPequena(layout.esc("El botón abre tu pedido; ahí confirmás. Abrir el correo no confirma nada."))
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    // ── Piezas compartidas ──────────────────────────────────────────────────────

    private void notaDeLaTienda(EntregaCorreoDatos d, StringBuilder cuerpo) {
        if (d.notaTienda() == null || d.notaTienda().isBlank()) return;
        cuerpo.append(layout.notaConTitulo(EmailLayoutHelper.FONDO_INFO, EmailLayoutHelper.AZUL, MENSAJE_TIENDA,
            "“" + layout.esc(d.notaTienda()) + "”", EmailLayoutHelper.TEXTO, "14px"));
    }

    private String saludo(EntregaCorreoDatos d) {
        return vacio(d.nombreComprador()) ? "Hola. " : "Hola, " + layout.esc(d.nombreComprador()) + ". ";
    }

    private String delaTienda(EntregaCorreoDatos d) {
        return vacio(d.tienda()) ? "" : " de " + layout.esc(d.tienda());
    }

    /** Nombre de la tienda escapado, o «la tienda» si no hay nombre. */
    private String tiendaOGenerico(EntregaCorreoDatos d) {
        return vacio(d.tienda()) ? "la tienda" : layout.esc(d.tienda());
    }

    private static boolean vacio(String s) {
        return s == null || s.isBlank();
    }
}
