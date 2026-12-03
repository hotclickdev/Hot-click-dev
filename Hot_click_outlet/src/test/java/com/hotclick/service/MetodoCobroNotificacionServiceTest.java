package com.hotclick.service;

import com.hotclick.model.Empresa;
import com.hotclick.model.Usuario;
import com.hotclick.service.email.NotificacionNegocioEmailSender;
import com.hotclick.service.whatsapp.WhatsAppMessageSender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("MetodoCobroNotificacionService")
class MetodoCobroNotificacionServiceTest {

    @Mock WhatsAppMessageSender whatsAppMessageSender;
    @Mock NotificacionNegocioEmailSender negocioEmailSender;
    @InjectMocks MetodoCobroNotificacionService service;

    @Test
    @DisplayName("avisa por WhatsApp y email")
    void avisa_whatsapp_y_email() {
        service.avisarCambioPendiente(empresa(), usuario(), "SINPE Móvil", "••••-1111");

        verify(whatsAppMessageSender).enviarTextoFijo(eq("0000-0004"), eq(9L), eq(4L), anyString());
        verify(negocioEmailSender).enviarCambioCobroPendiente(
                eq("ana@taller.cr"), eq("Ana"), eq("SINPE Móvil"), eq("••••-1111"));
    }

    @Test
    @DisplayName("el aviso usa máscara, no el número completo")
    void texto_solo_mascara() {
        String texto = MetodoCobroNotificacionService.textoAviso("SINPE Móvil", "••••-1111");
        assertThat(texto).contains("••••-1111");
        assertThat(texto).doesNotContain("00001111");
    }

    private static Empresa empresa() {
        Empresa e = new Empresa();
        e.setId(9L);
        e.setTelefonoEmpresa("00000009");
        return e;
    }

    private static Usuario usuario() {
        Usuario u = new Usuario();
        u.setId(4L);
        u.setNombre("Ana");
        u.setCorreo("ana@taller.cr");
        u.setTelefono("0000-0004");
        return u;
    }
}
