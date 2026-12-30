package com.hotclick.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** O645: verificación de correo, clerk-sync y borrado público de sesión o carrito con tope por IP. */
class RateLimitingFilterPublicAuthDeleteTest {

    /** Cupos consumidos por llave: cuenta de verdad, así se ve qué rutas comparten bucket. */
    private final Map<String, Integer> usos = new HashMap<>();

    private RateLimitingFilter filtro() {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(anyString(), anyInt(), anyInt())).thenAnswer(inv ->
            usos.merge(inv.getArgument(0), 1, Integer::sum) <= inv.<Integer>getArgument(1));
        ClientIpResolver ip = mock(ClientIpResolver.class);
        when(ip.resolve(any())).thenReturn("1.2.3.4");
        RateLimitingFilter f = new RateLimitingFilter();
        ReflectionTestUtils.setField(f, "rateLimiter", rl);
        ReflectionTestUtils.setField(f, "clientIpResolver", ip);
        ReflectionTestUtils.setField(f, "auditService", mock(com.hotclick.service.SecurityAuditService.class));
        return f;
    }

    private MockHttpServletResponse llamar(RateLimitingFilter f, String metodo, String uri) throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        f.doFilter(new MockHttpServletRequest(metodo, uri), res, new MockFilterChain());
        return res;
    }

    private void agotaA(String metodo, String uri, int max) throws Exception {
        RateLimitingFilter f = filtro();
        for (int i = 0; i < max; i++) {
            assertThat(llamar(f, metodo, uri).getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse res = llamar(f, metodo, uri);
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(res.getContentAsString()).contains("Demasiados intentos");
    }

    @Test
    void verificarCorreoNegocio_cincoPorMinuto() throws Exception {
        agotaA("POST", "/api/auth/verificar-correo-negocio", 5);
    }

    @Test
    void verifyRegistration_cincoPorMinuto() throws Exception {
        agotaA("POST", "/api/auth/verify-registration", 5);
    }

    @Test
    void clerkSync_diezPorMinuto() throws Exception {
        agotaA("POST", "/api/auth/clerk-sync", 10);
    }

    @Test
    void borrarSesionDelAsistente_cambiarElTokenNoAbreOtroCupo() throws Exception {
        RateLimitingFilter f = filtro();
        for (int i = 0; i < 20; i++) {
            assertThat(llamar(f, "DELETE", "/api/public/shopping-assistant/session/s" + i).getStatus()).isEqualTo(200);
        }
        assertThat(llamar(f, "DELETE", "/api/public/shopping-assistant/session/otra").getStatus()).isEqualTo(429);
    }

    @Test
    void borrarCarrito_porIdYPorTokenCompartenCupo() throws Exception {
        RateLimitingFilter f = filtro();
        for (int i = 0; i < 20; i++) {
            assertThat(llamar(f, "DELETE", "/api/cart/abandoned/" + i).getStatus()).isEqualTo(200);
        }
        assertThat(llamar(f, "DELETE", "/api/cart/abandoned/recover/tok").getStatus()).isEqualTo(429);
    }

    @Test
    void elBorradoNoGastaElCupoDeCrearNiDeLeerElCarrito() throws Exception {
        RateLimitingFilter f = filtro();
        llamar(f, "DELETE", "/api/cart/abandoned/1");
        llamar(f, "POST", "/api/cart/abandoned");
        llamar(f, "GET", "/api/cart/abandoned/session/x");
        assertThat(usos).hasSize(3).containsValue(1).doesNotContainValue(2);
    }
}
