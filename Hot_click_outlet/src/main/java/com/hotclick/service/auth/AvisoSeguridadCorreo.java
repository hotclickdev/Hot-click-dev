package com.hotclick.service.auth;

import com.hotclick.model.Usuario;
import com.hotclick.service.ResendEmailService;
import com.hotclick.service.email.EmailLayoutHelper;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Aviso de seguridad al correo de la cuenta. Un fallo de envío no rompe el flujo: solo se registra la clase de la excepción. */
final class AvisoSeguridadCorreo {

    private static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private AvisoSeguridadCorreo() {}

    static void enviar(ResendEmailService correo, EmailLayoutHelper layout, Logger log,
                       Usuario usuario, String titulo, String detalle) {
        try {
            String cuando = LocalDateTime.now(Constants.ZONA_CR).format(FECHA_HORA);
            String html = layout.abrirHtml()
                + layout.headerConIcono(EmailLayoutHelper.FONDO_INFO, "candado", layout.esc(titulo), "Aviso de seguridad de HotClick.")
                + layout.abrirCuerpo()
                + layout.notaPequena(layout.esc(detalle) + " Fecha y hora (Costa Rica): " + cuando + ".")
                + layout.notaPequena("Si no fuiste vos, actuá ya: entrá a HotClick, cambiá tu contraseña ya y avisale a soporte.")
                + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
            correo.send(usuario.getCorreo(), titulo + " — HotClick", html);
        } catch (RuntimeException e) {
            log.warn("[aviso-seguridad] aviso por correo falló: {}", e.getClass().getSimpleName());
        }
    }
}
