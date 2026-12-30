package com.hotclick.service.email;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Correos de pedido cancelado por la tienda o por HotClick: al comprador (quién canceló, motivo si lo hay, qué pasa con
 * su dinero) y al negocio (confirmación de la cancelación y su efecto). El comprador que cancela su propio pedido sigue
 * con {@link PedidoCanceladoEmailBuilder}. Voseo, un solo botón, todo texto variable escapado.
 *
 * <p>El correo al negocio no lleva nombre, correo ni token del comprador.
 */
@Component
class CancelacionEmailBuilder {

    static final String REEMBOLSO = "Si ya habías pagado, el reembolso se gestiona aparte y te avisamos cuando esté listo.";
    static final String SIN_COBRO = "No se te hizo ningún cobro.";
    static final String MOTIVO = "Motivo";

    @Autowired private EmailLayoutHelper layout;

    // ── Comprador ───────────────────────────────────────────────────────────────

    String asuntoComprador(CancelacionCorreoDatos d) {
        return d.canceladoPor() == CancelacionCorreoDatos.Quien.HOTCLICK
            ? "HotClick canceló tu pedido #" + d.numeroPedido()
            : tiendaSola(d) + " canceló tu pedido #" + d.numeroPedido();
    }

    String buildComprador(CancelacionCorreoDatos d) {
        String numero = layout.esc(d.numeroPedido());
        String quien = d.canceladoPor() == CancelacionCorreoDatos.Quien.HOTCLICK ? "HotClick" : tiendaEsc(d);
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append(layout.parrafo(saludo(d.nombreComprador()) + quien + " canceló tu pedido #" + numero
            + monto(d) + "."));
        motivo(d, cuerpo);
        cuerpo.append(layout.parrafo(layout.esc(d.conCobro() ? REEMBOLSO : SIN_COBRO)));
        cuerpo.append(layout.parrafo(layout.esc("Si no lo esperabas, escribinos por WhatsApp con tu número de pedido y lo revisamos.")));
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_ALERTA, "alerta", "Tu pedido fue cancelado",
                "Pedido #" + numero + " · cancelado por " + quien)
            + layout.abrirCuerpo()
            + cuerpo
            + layout.cta(layout.urlSeguimiento(d.tokenSeguimiento()), "Ver mi pedido")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    // ── Negocio ─────────────────────────────────────────────────────────────────

    String asuntoNegocio(CancelacionCorreoDatos d) {
        return d.canceladoPor() == CancelacionCorreoDatos.Quien.HOTCLICK
            ? "HotClick canceló el pedido #" + d.numeroPedido() + " de tu tienda"
            : "Cancelaste el pedido #" + d.numeroPedido();
    }

    String buildNegocio(CancelacionCorreoDatos d) {
        String numero = layout.esc(d.numeroPedido());
        boolean hotclick = d.canceladoPor() == CancelacionCorreoDatos.Quien.HOTCLICK;
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append(layout.parrafo(saludoNegocio(d) + (hotclick ? "HotClick canceló" : "Cancelaste")
            + " el pedido #" + numero + "."));
        if (d.monto() != null && d.monto() > 0) {
            cuerpo.append(layout.tablaMontos(
                layout.filaMonto("Pedido", "#" + numero, false)
              + layout.filaMonto("Total del pedido", layout.esc(layout.monto(d.monto())), true)));
        }
        motivo(d, cuerpo);
        cuerpo.append(layout.parrafo(layout.esc(d.conCobro()
            ? "El pedido ya estaba pagado: el reembolso al comprador se gestiona aparte y esta venta no se acredita a tu saldo."
            : "El pedido no tenía cobro, así que no cambia tu saldo.")));
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_ALERTA, "alerta", "Pedido cancelado",
                "Pedido #" + numero + (hotclick ? " · cancelado por HotClick" : " · cancelado por tu tienda"))
            + layout.abrirCuerpo()
            + cuerpo
            + layout.cta(layout.urlSitio("/admin/pedidos"), "Ver mis pedidos")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    // ── Piezas compartidas ──────────────────────────────────────────────────────

    private void motivo(CancelacionCorreoDatos d, StringBuilder cuerpo) {
        if (d.motivo() == null) return;
        cuerpo.append(layout.notaConTitulo(EmailLayoutHelper.FONDO_INFO, EmailLayoutHelper.AZUL, MOTIVO,
            "“" + layout.esc(d.motivo()) + "”", EmailLayoutHelper.TEXTO, "14px"));
    }

    private String monto(CancelacionCorreoDatos d) {
        return d.monto() != null && d.monto() > 0 ? " por " + layout.esc(layout.monto(d.monto())) : "";
    }

    private String saludo(String nombre) {
        return nombre == null || nombre.isBlank() ? "Hola. " : "Hola, " + layout.esc(nombre) + ". ";
    }

    private String saludoNegocio(CancelacionCorreoDatos d) {
        return d.tienda() == null || d.tienda().isBlank() ? "Hola. " : "Hola, " + layout.esc(d.tienda()) + ". ";
    }

    /** Nombre de la tienda sin escapar para el asunto (el asunto es texto plano), o «La tienda». */
    private static String tiendaSola(CancelacionCorreoDatos d) {
        return d.tienda() == null || d.tienda().isBlank() ? "La tienda" : d.tienda().replaceAll("\\p{Cntrl}", " ").trim();
    }

    private String tiendaEsc(CancelacionCorreoDatos d) {
        return d.tienda() == null || d.tienda().isBlank() ? "la tienda" : layout.esc(d.tienda());
    }
}
