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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("[Passkeys] login/start: límite por correo e IP y respuestas iguales")
class WebAuthnLoginStartTest {

    private WebAuthnService servicio;
    private RateLimiter limiter;
    private AuthSupport authSupport;
    private WebAuthnController controller;
    private String ip;
    /** Contadores de un limitador de verdad: cada llave cuenta sus pedidos y niega al pasar el máximo. */
    private final Map<String, Integer> contadores = new HashMap<>();

    @BeforeEach
    void preparar() throws Exception {
        servicio = mock(WebAuthnService.class);
        limiter = mock(RateLimiter.class);
        authSupport = mock(AuthSupport.class);
        ip = "1.2.3.4";
        when(authSupport.ipCliente(any())).thenAnswer(i -> ip);
        when(limiter.tryAcquire(anyString(), anyInt(), anyInt())).thenAnswer(i ->
            contadores.merge(i.getArgument(0, String.class), 1, Integer::sum) <= i.getArgument(1, Integer.class));
        when(servicio.startAuthentication(anyString())).thenReturn("{\"publicKey\":{}}");
        // El tempToken de prueba es el propio correo: su dueño es quien el token dice ser.
        JwtUtil jwt = mock(JwtUtil.class);
        when(jwt.isTempToken(anyString())).thenReturn(true);
        when(jwt.extractUsername(anyString())).thenAnswer(i -> i.getArgument(0));
        controller = new WebAuthnController(servicio, mock(UsuarioRepository.class), jwt,
            mock(RefreshTokenService.class), mock(PermisoRepository.class), authSupport);
        ReflectionTestUtils.setField(controller, "loginLimite", new PasskeyLoginLimite(limiter));
    }

    private ResponseEntity<?> start(String email) {
        Map<String, String> cuerpo = new HashMap<>();
        cuerpo.put("email", email);
        cuerpo.put("tempToken", email == null ? null : email.trim());
        return controller.loginStart(cuerpo, new MockHttpServletRequest());
    }

    @Test
    @DisplayName("sin el tempToken del paso de contraseña, o con el de otra cuenta: 400, sin reto y sin gastar cupo")
    void sinPasoDeContrasena() throws Exception {
        Map<String, String> sinToken = Map.of("email", "ana@correo.com");
        Map<String, String> deOtra = Map.of("email", "ana@correo.com", "tempToken", "otra@correo.com");
        for (Map<String, String> cuerpo : java.util.List.of(sinToken, deOtra)) {
            var r = controller.loginStart(cuerpo, new MockHttpServletRequest());
            assertThat(r.getStatusCode().value()).isEqualTo(400);
            assertThat(r.getBody()).isEqualTo(Map.of("error", WebAuthnController.MSG_SOLICITUD_INVALIDA));
        }
        verify(servicio, never()).startAuthentication(anyString());
        verify(limiter, never()).tryAcquire(anyString(), anyInt(), anyInt());
    }

    private int estado(String email) {
        return start(email).getStatusCode().value();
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
        assertThat(controller.loginStart(null, new MockHttpServletRequest()).getStatusCode().value()).isEqualTo(400);
        verify(servicio, never()).startAuthentication(anyString());
        verify(limiter, never()).tryAcquire(anyString(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("sin cupo para ese correo desde esta IP: 429 y no se pide ningún reto")
    void sinCupo() throws Exception {
        for (int i = 0; i < 5; i++) assertThat(estado("ana@correo.com")).isEqualTo(200);

        var r = start("ana@correo.com");

        assertThat(r.getStatusCode().value()).isEqualTo(429);
        assertThat(r.getBody()).isEqualTo(Map.of("error", WebAuthnController.MSG_LIMITE));
        verify(servicio, times(5)).startAuthentication(anyString());
    }

    @Test
    @DisplayName("el 429 de un tercero desde su IP no lo hereda la dueña de la cuenta desde otra IP")
    void otraIpNoHeredaElBloqueo() {
        ip = "203.0.113.9";   // el tercero escribe el correo de la dueña hasta agotar su cupo
        for (int i = 0; i < 5; i++) assertThat(estado("admin@correo.com")).isEqualTo(200);
        assertThat(estado("admin@correo.com")).isEqualTo(429);

        ip = "198.51.100.7";  // la dueña, desde su casa
        assertThat(estado("admin@correo.com")).isEqualTo(200);
        assertThat(estado("Admin@Correo.com ")).isEqualTo(200);   // misma cuenta con otra caja: mismo cupo
    }

    @Test
    @DisplayName("mismo cupo y mismo 429 exista o no la cuenta (el limitador nunca consulta si existe)")
    void mismoTopeExistaONoLaCuenta() throws Exception {
        when(servicio.startAuthentication("existe@correo.com")).thenReturn("{\"publicKey\":{\"a\":1}}");
        when(servicio.startAuthentication("nadie@correo.com")).thenReturn("{\"publicKey\":{\"a\":2}}");

        for (String correo : new String[]{"existe@correo.com", "nadie@correo.com"}) {
            for (int i = 0; i < 5; i++) assertThat(estado(correo)).isEqualTo(200);
            var r = start(correo);
            assertThat(r.getStatusCode().value()).isEqualTo(429);
            assertThat(r.getBody()).isEqualTo(Map.of("error", WebAuthnController.MSG_LIMITE));
        }
    }

    @Test
    @DisplayName("tope global por correo: repartido en muchas IPs, el pedido 51 de la ventana recibe 429 aunque la IP esté dentro de su cupo")
    void topeGlobalPorCorreo() {
        int aceptados = 0;
        for (int n = 0; aceptados < 50; n++) {
            ip = "203.0.113." + n;
            for (int i = 0; i < 5 && aceptados < 50; i++) {
                assertThat(estado("admin@correo.com")).isEqualTo(200);
                aceptados++;
            }
        }

        ip = "192.0.2.1";   // una IP nueva, con todo su cupo propio
        assertThat(estado("admin@correo.com")).isEqualTo(429);
        assertThat(estado("otra-cuenta@correo.com")).isEqualTo(200);
    }

    @Test
    @DisplayName("una sola IP no agota el tope global: sus pedidos negados por su cupo propio no lo cuentan")
    void unaIpNoAgotaElGlobal() {
        for (int i = 0; i < 200; i++) estado("admin@correo.com");

        var global = contadores.entrySet().stream()
            .filter(e -> e.getKey().startsWith("webauthn:login-start:correo-global:")).findFirst().orElseThrow();
        assertThat(global.getValue()).isEqualTo(5);
    }

    @Test
    @DisplayName("las llaves del contador llevan el hash del correo y la IP reducida, nunca el correo")
    void llavesSinCorreo() {
        ip = "2001:db8:1:2::/64";
        start("Ana@Correo.com");
        start(" ana@correo.com ");

        assertThat(contadores).hasSize(2);
        for (String llave : contadores.keySet()) {
            assertThat(llave).startsWith("webauthn:login-start:correo").doesNotContain("ana").doesNotContain("correo.com");
        }
        assertThat(contadores.keySet()).anyMatch(l -> l.startsWith("webauthn:login-start:correo-ip:") && l.endsWith(":2001:db8:1:2::/64"));
        assertThat(contadores.values()).containsOnly(2);   // las dos variantes de caja cayeron en los mismos contadores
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
