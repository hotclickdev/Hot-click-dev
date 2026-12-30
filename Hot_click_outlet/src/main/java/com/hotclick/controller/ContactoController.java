package com.hotclick.controller;

import com.hotclick.service.ResendEmailService;
import com.hotclick.service.TurnstileFormGuard;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.HtmlUtils;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class ContactoController {

    private static final Logger log = LoggerFactory.getLogger(ContactoController.class);

    @Autowired private ResendEmailService resendEmailService;
    @Autowired private com.hotclick.service.TextModerationService textModerationService;
    @Autowired private TurnstileFormGuard turnstileFormGuard;

    @Value("${sendgrid.from-email}")
    private String fromEmail;

    @com.hotclick.security.PermiteLector // acción personal / de comprador
    @PostMapping("/contacto")
    public ResponseEntity<?> enviarMensaje(@RequestBody Map<String, String> body,
                                           HttpServletRequest httpRequest) {
        if (!turnstileFormGuard.verificado(body.get("turnstileToken"), httpRequest)) {
            return ResponseEntity.badRequest().body(Map.of("error", TurnstileFormGuard.MSG_ANTI_BOT));
        }
        String nombre  = campoLimpio(body.get("nombre"));
        String correo  = campoLimpio(body.get("correo"));
        String mensaje = campoLimpio(body.get("mensaje"));

        if (nombre.isEmpty() || correo.isEmpty() || mensaje.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Campos requeridos incompletos"));
        }
        if (nombre.length() > 120 || correo.length() > 254 || mensaje.length() > 3000) {
            return ResponseEntity.badRequest().body(Map.of("error", "Uno o más campos superan el límite de caracteres permitido"));
        }
        if (!correo.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Correo inválido"));
        }
        var textMod = textModerationService.moderar(nombre, mensaje);
        if (!textMod.safe()) {
            return ResponseEntity.badRequest().body(Map.of("error", "El mensaje contiene contenido no permitido"));
        }

        try {
            String html = "<div style='font-family:sans-serif;max-width:560px'>"
                + "<h2 style='color:#1747A8'>Nuevo mensaje de contacto</h2>"
                + "<table style='width:100%;border-collapse:collapse'>"
                + "<tr><td style='padding:8px;font-weight:bold;color:#555'>Nombre</td>"
                + "<td style='padding:8px'>" + HtmlUtils.htmlEscape(nombre) + "</td></tr>"
                + "<tr style='background:#f5f5f7'><td style='padding:8px;font-weight:bold;color:#555'>Correo</td>"
                + "<td style='padding:8px'><a href='mailto:" + HtmlUtils.htmlEscape(correo) + "'>"
                + HtmlUtils.htmlEscape(correo) + "</a></td></tr>"
                + "</table>"
                + "<div style='margin-top:16px;padding:16px;background:#f5f5f7;border-radius:8px'>"
                + "<strong style='color:#555'>Mensaje:</strong><br/><br/>"
                + HtmlUtils.htmlEscape(mensaje).replace("\n", "<br/>")
                + "</div>"
                + "<p style='margin-top:16px;font-size:12px;color:#999'>Enviado desde el formulario de contacto de HOTCLICK</p>"
                + "</div>";

            String asuntoNombre = nombre.replaceAll("\\p{Cntrl}", " ").replaceAll(" +", " ").trim();
            resendEmailService.send(fromEmail, "Nuevo mensaje de contacto — " + asuntoNombre, html);
            return ResponseEntity.ok(Map.of("ok", true));
        } catch (Exception e) {
            log.warn("Error al enviar el correo de contacto: {}", e.getClass().getSimpleName());
            return ResponseEntity.internalServerError().body(Map.of("error", "No se pudo enviar el mensaje"));
        }
    }

    /** Un campo ausente o enviado como null se trata como vacío. */
    private static String campoLimpio(String valor) {
        return valor == null ? "" : valor.trim();
    }
}
