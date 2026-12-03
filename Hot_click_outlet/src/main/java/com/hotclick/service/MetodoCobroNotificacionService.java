package com.hotclick.service;

import com.hotclick.model.Empresa;
import com.hotclick.model.Usuario;
import com.hotclick.service.email.NotificacionNegocioEmailSender;
import com.hotclick.service.whatsapp.WhatsAppMessageSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Aviso al vendedor cuando pide cambiar una cuenta de cobro ya guardada.
 * Avisa por WhatsApp y email. Nunca el número completo.
 */
@Service
public class MetodoCobroNotificacionService {

    private static final Logger log = LoggerFactory.getLogger(MetodoCobroNotificacionService.class);

    private final WhatsAppMessageSender whatsAppMessageSender;
    private final NotificacionNegocioEmailSender negocioEmailSender;

    public MetodoCobroNotificacionService(
            WhatsAppMessageSender whatsAppMessageSender,
            NotificacionNegocioEmailSender negocioEmailSender) {
        this.whatsAppMessageSender = whatsAppMessageSender;
        this.negocioEmailSender = negocioEmailSender;
    }

    public void avisarCambioPendiente(Empresa empresa, Usuario pide, String tipoCuenta, String mascaraNueva) {
        String texto = textoAviso(tipoCuenta, mascaraNueva);
        String telefono = telefonoDestino(empresa, pide);
        enviarWhatsApp(empresa, pide, telefono, texto);
        enviarEmail(pide, tipoCuenta, mascaraNueva);
    }

    private void enviarWhatsApp(Empresa empresa, Usuario pide, String telefono, String texto) {
        if (telefono == null || telefono.isBlank()) {
            return;
        }
        Long empresaId = empresa != null ? empresa.getId() : null;
        Long usuarioId = pide != null ? pide.getId() : null;
        whatsAppMessageSender.enviarTextoFijo(telefono, empresaId, usuarioId, texto);
    }

    private void enviarEmail(Usuario pide, String tipoCuenta, String mascaraNueva) {
        if (pide == null || pide.getCorreo() == null || pide.getCorreo().isBlank()) {
            return;
        }
        try {
            negocioEmailSender.enviarCambioCobroPendiente(
                    pide.getCorreo(), pide.getNombre(), tipoCuenta, mascaraNueva);
        } catch (Exception e) {
            log.error("[cobro-notif] email de cambio de cobro falló: {}", e.getMessage());
        }
    }

    static String textoAviso(String tipoCuenta, String mascaraNueva) {
        return "HotClick: pediste cambiar tu " + tipoCuenta + " a " + mascaraNueva
                + ". La cuenta vigente no cambia hasta que un admin lo apruebe.";
    }

    static String telefonoDestino(Empresa empresa, Usuario pide) {
        if (pide != null && pide.getTelefono() != null && !pide.getTelefono().isBlank()) {
            return pide.getTelefono();
        }
        if (empresa != null) {
            return empresa.getTelefonoEmpresa();
        }
        return null;
    }
}
