package com.hotclick.controller;

import com.hotclick.service.ResendEmailService;
import com.hotclick.service.TurnstileFormGuard;
import com.hotclick.utils.InputSanitizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("POST /api/public/solicitud-especial: anti-bot y validaciones antes del INSERT")
class SolicitudEspecialControllerTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ResendEmailService emailService = mock(ResendEmailService.class);
    private final InputSanitizer sanitizer = mock(InputSanitizer.class);
    private final TurnstileFormGuard guard = mock(TurnstileFormGuard.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(
                new SolicitudEspecialController(jdbc, emailService, sanitizer, guard)).build();
        when(guard.verificado(any(), any())).thenReturn(true);
    }

    private void limpiar(String nombre) {
        when(sanitizer.cleanWithLimit(nombre, 100)).thenReturn(nombre);
    }

    @Test
    @DisplayName("Turnstile no verificado → 400 MSG_ANTI_BOT, sin INSERT")
    void turnstileFallido400() throws Exception {
        when(guard.verificado(any(), any())).thenReturn(false);

        mvc.perform(post("/api/public/solicitud-especial")
                .param("nombre", "Juan")
                .param("whatsapp", "87654321")
                .param("turnstileToken", "tok"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value(TurnstileFormGuard.MSG_ANTI_BOT));

        verifyNoInteractions(jdbc);
    }

    @Test
    @DisplayName("WhatsApp inválido ('123') → 400 'WhatsApp inválido', sin INSERT")
    void whatsappInvalido400() throws Exception {
        String nombre = "Juan";
        limpiar(nombre);

        mvc.perform(post("/api/public/solicitud-especial")
                .param("nombre", nombre)
                .param("whatsapp", "123")
                .param("turnstileToken", "tok"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("WhatsApp inválido"));

        verifyNoInteractions(jdbc);
    }

    @Test
    @DisplayName("Nombre vacío tras limpiar → 400 'El nombre es requerido', sin INSERT")
    void nombreVacio400() throws Exception {
        when(sanitizer.cleanWithLimit("   ", 100)).thenReturn("   ");

        mvc.perform(post("/api/public/solicitud-especial")
                .param("nombre", "   ")
                .param("whatsapp", "87654321")
                .param("turnstileToken", "tok"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("El nombre es requerido"));

        verifyNoInteractions(jdbc);
    }

    @Test
    @DisplayName("Caso feliz → INSERT con valores limpios, 200 con id y mensaje; el email puede fallar sin cambiar el 200")
    void casoFeliz200() throws Exception {
        String nombre = "Juan";
        limpiar(nombre);
        when(sanitizer.cleanWithLimit("juan@example.test", 150)).thenReturn("juan@example.test");
        when(sanitizer.cleanWithLimit("Busco un producto X", 1000)).thenReturn("Busco un producto X");
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(), any(), any(), any())).thenReturn(42L);
        doThrow(new RuntimeException("smtp caido")).when(emailService)
            .send(anyString(), anyString(), anyString());

        mvc.perform(post("/api/public/solicitud-especial")
                .param("nombre", nombre)
                .param("whatsapp", "87654321")
                .param("correo", "juan@example.test")
                .param("descripcion", "Busco un producto X")
                .param("turnstileToken", "tok"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(42))
            .andExpect(jsonPath("$.mensaje").value(
                "Solicitud recibida. El equipo de HOTCLICK te contacta pronto por WhatsApp."));

        verify(jdbc).queryForObject(contains("hot_click_solicitud_especial_tb"), eq(Long.class),
            eq("Juan"), eq("87654321"), eq("juan@example.test"), eq("Busco un producto X"));
    }
}
