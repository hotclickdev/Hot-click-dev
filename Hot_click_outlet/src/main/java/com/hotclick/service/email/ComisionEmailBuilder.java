package com.hotclick.service.email;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Correo al negocio por el resultado de verificar su inscripción en Hacienda y lo que significa para su comisión.
 * Aprobada: dice la comisión de antes y la de ahora. Rechazada: dice que la comisión sigue igual, el motivo y cómo
 * corregir. Un solo botón; sin cédula ni datos fiscales.
 */
@Component
class ComisionEmailBuilder {

    @Autowired private EmailLayoutHelper layout;

    String asunto(ComisionCorreoDatos d) {
        return d.aprobada()
            ? "Verificamos tu facturación: tu comisión baja a " + pct(d.pctDespues())
            : "No pudimos verificar tu inscripción en Hacienda";
    }

    String build(ComisionCorreoDatos d) {
        return d.aprobada() ? aprobada(d) : rechazada(d);
    }

    private String aprobada(ComisionCorreoDatos d) {
        String antes = layout.esc(pct(d.pctAntes()));
        String despues = layout.esc(pct(d.pctDespues()));
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append(layout.parrafo(saludo(d) + "Verificamos tu inscripción en Hacienda. Desde ahora tu comisión por venta baja."));
        cuerpo.append(layout.tablaMontos(
            layout.filaMonto("Comisión antes", antes, false)
          + layout.filaMonto("Comisión ahora", despues, true)));
        cuerpo.append(layout.parrafo(layout.esc("Aplica a las ventas nuevas. Las ventas que ya se cobraron o liquidaron no cambian.")));
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_EXITO, "check", "Tu facturación quedó verificada",
                "Tu comisión ahora es " + despues + ".")
            + layout.abrirCuerpo()
            + cuerpo
            + layout.cta(layout.urlSitio("/admin/configuracion"), "Ver mi configuración")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    private String rechazada(ComisionCorreoDatos d) {
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append(layout.parrafo(saludo(d) + "Revisamos tu inscripción en Hacienda y todavía no pudimos verificarla."));
        if (d.motivo() != null) {
            cuerpo.append(layout.notaConTitulo(EmailLayoutHelper.FONDO_INFO, EmailLayoutHelper.AZUL, "Motivo",
                "“" + layout.esc(d.motivo()) + "”", EmailLayoutHelper.TEXTO, "14px"));
        }
        cuerpo.append(layout.parrafo(layout.esc("Tu comisión por venta sigue en " + pct(d.pctDespues())
            + ". Corregí tus datos fiscales y volvé a enviarlos para que los revisemos de nuevo.")));
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_AVISO, "alerta", "No pudimos verificar tu inscripción",
                "Tu comisión no cambia.")
            + layout.abrirCuerpo()
            + cuerpo
            + layout.cta(layout.urlSitio("/admin/configuracion"), "Revisar mis datos fiscales")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    /** 23.00 → «23 %», 10.50 → «10,5 %». */
    static String pct(BigDecimal valor) {
        if (valor == null) return "";
        String s = valor.stripTrailingZeros().toPlainString().replace('.', ',');
        return s + " %";
    }

    private String saludo(ComisionCorreoDatos d) {
        return d.tienda() == null || d.tienda().isBlank() ? "Hola. " : "Hola, " + layout.esc(d.tienda()) + ". ";
    }
}
