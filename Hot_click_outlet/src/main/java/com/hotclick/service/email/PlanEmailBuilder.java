package com.hotclick.service.email;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Correos de plan al negocio: la prueba gratis terminó sin pago y la tienda quedó suspendida por falta de pago. Dicen la
 * fecha, qué pasa con la tienda y su información, y llevan un solo botón a la pantalla de planes. Sin montos que no
 * estén en el plan elegido y sin datos de tarjeta.
 */
@Component
class PlanEmailBuilder {

    @Autowired private EmailLayoutHelper layout;

    String asunto(PlanCorreoDatos d) {
        return d.tipo() == PlanCorreoDatos.Tipo.PRUEBA_TERMINADA
            ? "Tu prueba gratis de HotClick terminó"
            : "Tu tienda en HotClick está suspendida por falta de pago";
    }

    String build(PlanCorreoDatos d) {
        return d.tipo() == PlanCorreoDatos.Tipo.PRUEBA_TERMINADA ? pruebaTerminada(d) : suspendido(d);
    }

    private String pruebaTerminada(PlanCorreoDatos d) {
        String fecha = layout.esc(CorreoFechas.larga(d.fecha()));
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append(layout.parrafo(saludo(d) + "Tu prueba gratis terminó el " + fecha + " y todavía no registramos el pago de tu plan."));
        cuerpo.append(layout.parrafo(d.diasGracia() > 0
            ? "Tu tienda sigue vendiendo durante " + d.diasGracia() + " días de gracia. Elegí y pagá tu plan en ese plazo para no interrumpir tus ventas."
            : "Elegí y pagá tu plan para no interrumpir tus ventas."));
        cuerpo.append(layout.parrafo(layout.esc("Si no pagás, la tienda se oculta del catálogo y deja de vender. No borramos tus productos ni tus pedidos: "
            + "al pagar, todo vuelve como estaba.")));
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_AVISO, "alerta", "Tu prueba gratis terminó",
                "Terminó el " + fecha + ".")
            + layout.abrirCuerpo()
            + cuerpo
            + layout.cta(layout.urlSitio("/admin/billing/planes"), "Elegir mi plan")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    private String suspendido(PlanCorreoDatos d) {
        String fecha = layout.esc(CorreoFechas.larga(d.fecha()));
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append(layout.parrafo(saludo(d) + "Suspendimos tu tienda el " + fecha + " porque no recibimos el pago de tu plan."));
        cuerpo.append(layout.parrafo(layout.esc("Mientras esté suspendida no aparece en el catálogo ni recibe ventas. "
            + "No borramos nada: tus productos y pedidos siguen guardados.")));
        cuerpo.append(layout.parrafo(layout.esc("En cuanto se confirme tu pago, la tienda se reactiva sola.")));
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_ALERTA, "alerta", "Tu tienda está suspendida",
                "Suspendida el " + fecha + ".")
            + layout.abrirCuerpo()
            + cuerpo
            + layout.cta(layout.urlSitio("/admin/billing/planes"), "Pagar mi plan")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    private String saludo(PlanCorreoDatos d) {
        return d.tienda() == null || d.tienda().isBlank() ? "Hola. " : "Hola, " + layout.esc(d.tienda()) + ". ";
    }
}
