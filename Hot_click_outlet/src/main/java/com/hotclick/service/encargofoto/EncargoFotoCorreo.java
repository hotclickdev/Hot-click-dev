package com.hotclick.service.encargofoto;

import com.hotclick.model.SolicitudServicio;
import com.hotclick.service.ResendEmailService;
import com.hotclick.service.contacto.ContactoTextoFiltro;
import com.hotclick.service.email.EmailLayoutHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Correos de los encargos. En el log solo va el número de encargo. */
@Component
public class EncargoFotoCorreo {

    private static final Logger log = LoggerFactory.getLogger(EncargoFotoCorreo.class);

    private final ResendEmailService correo;
    private final EmailLayoutHelper layout;

    public EncargoFotoCorreo(ResendEmailService correo, EmailLayoutHelper layout) {
        this.correo = correo;
        this.layout = layout;
    }

    /** Respuesta del administrador al comprador. */
    public boolean responder(String destino, SolicitudServicio encargo, String mensaje) {
        String html = layout.abrirHtml()
            + layout.header("Tenemos novedades de tu encargo", "Encargo #" + encargo.getId())
            + layout.abrirCuerpo()
            + parrafo("Nos pediste: " + layout.esc(encargo.getDescripcion()))
            + parrafo("<strong>" + layout.esc(mensaje) + "</strong>")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
        return enviar(destino, "Respuesta a tu encargo #" + encargo.getId(), html, encargo.getId());
    }

    /**
     * Aviso a un negocio autorizado por el comprador. Va el pedido y nada más: ni nombre, ni correo, ni teléfono,
     * ni foto; y si el comprador escribió su contacto en la descripción, sale oculto.
     */
    public boolean avisarNegocio(String destino, SolicitudServicio encargo) {
        String html = layout.abrirHtml()
            + layout.header("Alguien busca un producto que quizás tenés", "Encargo #" + encargo.getId())
            + layout.abrirCuerpo()
            + parrafo("Buscan: <strong>" + layout.esc(ContactoTextoFiltro.ocultar(encargo.getDescripcion())) + "</strong>")
            + (encargo.getCantidad() == null ? "" : parrafo("Cantidad: " + encargo.getCantidad()))
            + (encargo.getPresupuesto() == null ? "" : parrafo("Presupuesto: " + layout.esc(encargo.getPresupuesto())))
            + parrafo("Si lo tenés, publicalo en tu tienda y contale a HotClick con el número de encargo. "
                + "Nosotros le avisamos al comprador.")
            + layout.cta(layout.urlSitio("/admin"), "Ir a mi panel")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
        return enviar(destino, "Un comprador busca un producto (encargo #" + encargo.getId() + ")", html, encargo.getId());
    }

    /** Aviso interno de que entró un encargo. Sin datos del comprador. */
    public boolean avisarAdmin(String destino, Long encargoId) {
        String html = layout.abrirHtml()
            + layout.header("Entró un encargo por foto", "Encargo #" + encargoId)
            + layout.abrirCuerpo()
            + parrafo("El pedido, el contacto y la foto están en la bandeja de encargos.")
            + layout.cta(layout.urlSitio("/plataforma/operacion/encargos"), "Ver la bandeja")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
        return enviar(destino, "Encargo por foto #" + encargoId, html, encargoId);
    }

    private boolean enviar(String destino, String asunto, String html, Long encargoId) {
        if (destino == null || destino.isBlank()) return false;
        try {
            correo.send(destino, asunto, html);
            return true;
        } catch (RuntimeException e) {
            log.warn("[encargo-foto] No salió el correo del encargo {}: {}", encargoId, e.getClass().getSimpleName());
            return false;
        }
    }

    private static String parrafo(String html) {
        return "<p style=\"margin:0 0 12px\">" + html + "</p>";
    }
}
