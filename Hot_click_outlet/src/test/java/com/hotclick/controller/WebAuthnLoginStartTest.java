package com.hotclick.controller;

import com.hotclick.repository.PermisoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.JwtUtil;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.WebAuthnService;
import com.hotclick.service.auth.AuthSupport;
import com.hotclick.service.auth.PasskeyLoginLimite;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("[Passkeys] login/start: límite por correo y respuestas iguales")
class WebAuthnLoginStartTest {

    private WebAuthnService servicio;
    private RateLimiter limiter;
    private WebAuthnController controller;

    @BeforeEach
    void preparar() throws Exception {
        servicio = mock(WebAuthnService.class);
        limiter = mock(RateLimiter.class);
        when(limiter.tryAcquire(anyString(), anyInt(), anyInt())).thenReturn(true);
        when(servicio.startAuthentication(anyString())).thenReturn("{\"publicKey\":{}}");
        controller = new WebAuthnController(servicio, mock(UsuarioRepository.class), mock(JwtUtil.class),
            mock(RefreshTokenService.class), mock(PermisoRepository.class), mock(AuthSupport.class));
        ReflectionTestUtils.setField(controller, "loginLimite", new PasskeyLoginLimite(limiter));
    }

    private ResponseEntity<?> start(String email) {
        Map<String, String> cuerpo = new HashMap<>();
        cuerpo.put("email", email);
        return controller.loginStart(cuerpo);
    }

    @Test
    @DisplayName("correo válido: 200 con las opciones, pidiéndolas con el correo sin espacios")
    void ok() throws Exception {
        var r = start("  ana@correo.com ");

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody()).isEqualTo(Map.of("options", "{\"publicKey\":{}}"));
        verify(servicio).startAuthentication("ana@correo.com");
    }

    @Test
    @DisplayName("correo ausente, vacío, sin arroba o larguísimo: mismo 400 y no se toca el servicio ni el contador")
    void invalidos() throws Exception {
        String largo = "a".repeat(200) + "@correo.com";
        for (String malo : new String[]{null, "", "   ", "sin-arroba", largo}) {
            var r = start(malo);
            assertThat(r.getStatusCode().value()).isEqualTo(400);
            assertThat(r.getBody()).isEqualTo(Map.of("error", WebAuthnController.MSG_SOLICITUD_INVALIDA));
        }
        assertThat(controller.loginStart(null).getStatusCode().value()).isEqualTo(400);
        verify(servicio, never()).startAuthentication(anyString());
        verify(limiter, never()).tryAcquire(anyString(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("sin cupo para ese correo: 429 y no se pide ningún reto")
    void sinCupo() throws Exception {
        when(limiter.tryAcquire(anyString(), anyInt(), anyInt())).thenReturn(false);

        var r = start("ana@correo.com");

        assertThat(r.getStatusCode().value()).isEqualTo(429);
        assertThat(r.getBody()).isEqualTo(Map.of("error", WebAuthnController.MSG_LIMITE));
        verify(servicio, never()).startAuthentication(anyString());
    }

    @Test
    @DisplayName("cuenta el correo con un hash (sin el correo en la llave) y las variantes de caja comparten cupo")
    void llaveSinCorreo() {
        start("Ana@Correo.com");
        start(" ana@correo.com ");

        var llave = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(limiter, org.mockito.Mockito.times(2)).tryAcquire(llave.capture(), org.mockito.ArgumentMatchers.eq(5), org.mockito.ArgumentMatchers.eq(300));
        assertThat(llave.getAllValues().get(0)).isEqualTo(llave.getAllValues().get(1))
            .startsWith("webauthn:login-start:correo:")
            .doesNotContain("ana").doesNotContain("correo.com");
    }

    @Test
    @DisplayName("el sexto intento de un mismo correo en la ventana recibe 429, exista o no la cuenta")
    void sextoIntento429() throws Exception {
        AtomicInteger veces = new AtomicInteger();
        when(limiter.tryAcquire(anyString(), anyInt(), anyInt())).thenAnswer(i -> veces.incrementAndGet() <= (int) i.getArgument(1));

        for (int i = 0; i < 5; i++) assertThat(start("nadie@correo.com").getStatusCode().value()).isEqualTo(200);
        assertThat(start("nadie@correo.com").getStatusCode().value()).isEqualTo(429);
    }

    @Test
    @DisplayName("si el servicio falla, el error es genérico: no sale el mensaje de la excepción")
    void errorGenerico() throws Exception {
        when(servicio.startAuthentication("ana@correo.com")).thenThrow(new IllegalStateException("credentialId inválido: abc"));
        when(servicio.startAuthentication("otra@correo.com")).thenThrow(new IllegalArgumentException("Usuario no encontrado"));

        var a = start("ana@correo.com");
        var b = start("otra@correo.com");

        assertThat(a.getStatusCode().value()).isEqualTo(400);
        assertThat(a.getBody()).isEqualTo(Map.of("error", WebAuthnController.MSG_SOLICITUD_INVALIDA));
        assertThat(b.getBody()).isEqualTo(a.getBody());
    }
}
