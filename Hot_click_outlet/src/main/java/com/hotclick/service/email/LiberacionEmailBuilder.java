package com.hotclick.service.email;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Correo al negocio cuando el comprador confirma que recibió un pedido de envío propio y se le libera el dinero (G11).
 * El monto es el neto que el ledger acreditó en esa confirmación, nunca un cálculo aparte. Sin datos del comprador.
 */
@Component
class LiberacionEmailBuilder {

    @Autowired private EmailLayoutHelper layout;

    String asunto(LiberacionCorreoDatos d) {
        return "El comprador confirmó el pedido #" + d.numeroPedido() + ": liberamos " + layout.monto(montoInt(d));
    }

    String build(LiberacionCorreoDatos d) {
        String numero = layout.esc(d.numeroPedido());
        String monto = layout.esc(layout.monto(montoInt(d)));
        String saludo = d.tienda() == null || d.tienda().isBlank() ? "Hola. " : "Hola, " + layout.esc(d.tienda()) + ". ";
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append(layout.parrafo(saludo + "El comprador confirmó que recibió el pedido #" + numero + "."));
        cuerpo.append(layout.tablaMontos(
            layout.filaMonto("Pedido", "#" + numero, false)
          + layout.filaMonto("Acreditado a tu saldo", monto, true)));
        cuerpo.append(layout.parrafo(layout.esc("Es el monto neto, ya descontada la comisión de HotClick. "
            + "Lo ves en Mi dinero y entra en tu próxima liquidación.")));
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_EXITO, "check", "Tu dinero fue liberado",
                "Pedido #" + numero + " · " + monto)
            + layout.abrirCuerpo()
            + cuerpo
            + layout.cta(layout.urlSitio("/admin"), "Ver Mi dinero")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    private static Integer montoInt(LiberacionCorreoDatos d) {
        return (int) Math.min(Math.max(d.montoLiberado(), 0L), Integer.MAX_VALUE);
    }
}
