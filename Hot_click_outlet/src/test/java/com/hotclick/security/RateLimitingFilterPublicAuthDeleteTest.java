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

/** O645 y G0115000: rutas públicas de auth, borrado público y GET de solo lectura con tope por IP. */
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

    private void agotaA(String metodo, String uri, int max, String mensaje) throws Exception {
        RateLimitingFilter f = filtro();
        for (int i = 0; i < max; i++) {
            assertThat(llamar(f, metodo, uri).getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse res = llamar(f, metodo, uri);
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(res.getContentAsString()).contains(mensaje);
    }

    private void agotaPost(String uri, int max) throws Exception {
        agotaA("POST", uri, max, "Demasiados intentos");
    }

    private void agotaGet(String uri, int max) throws Exception {
        agotaA("GET", uri, max, "Demasiadas solicitudes");
    }

    @Test
    void verificarCorreoNegocio_cincoPorMinuto() throws Exception {
        agotaPost("/api/auth/verificar-correo-negocio", 5);
    }

    @Test
    void verifyRegistration_cincoPorMinuto() throws Exception {
        agotaPost("/api/auth/verify-registration", 5);
    }

    @Test
    void seleccionarEmpresa_diezPorMinuto() throws Exception {
        agotaPost("/api/auth/seleccionar-empresa", 10);
    }

    @Test
    void clerkSync_diezPorMinuto() throws Exception {
        agotaPost("/api/auth/clerk-sync", 10);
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

    @Test
    void getServiciosFotos_treintaPorMinuto() throws Exception {
        agotaGet("/api/servicios/fotos/test.jpg", 30);
    }

    @Test
    void getOtrasRutasPublicas_topePorRuta() throws Exception {
        agotaGet("/api/testimonios", 60);
        agotaGet("/api/cart/abandoned", 30);
        agotaGet("/api/cotizaciones/publica", 30);
        agotaGet("/api/homepage", 60);
        agotaGet("/api/planes", 300);
        agotaGet("/api/billing/planes", 300);
    }
}
