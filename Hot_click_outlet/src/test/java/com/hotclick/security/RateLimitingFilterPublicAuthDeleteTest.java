package com.hotclick.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** G0115000: rutas públicas de auth (POST), borrado público (DELETE) y GET de solo lectura con tope por IP. */
class RateLimitingFilterPublicAuthDeleteTest {

    private RateLimitingFilter filtro(RateLimiter rl) {
        RateLimitingFilter f = new RateLimitingFilter();
        ClientIpResolver ip = mock(ClientIpResolver.class);
        when(ip.resolve(any())).thenReturn("1.2.3.4");
        ReflectionTestUtils.setField(f, "rateLimiter", rl);
        ReflectionTestUtils.setField(f, "clientIpResolver", ip);
        ReflectionTestUtils.setField(f, "auditService", mock(com.hotclick.service.SecurityAuditService.class));
        return f;
    }

    private MockHttpServletResponse llamar(RateLimitingFilter f, String metodo, String uri) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest(metodo, uri);
        MockHttpServletResponse res = new MockHttpServletResponse();
        f.doFilter(req, res, new MockFilterChain());
        return res;
    }

    private void verificarPost(String uri, int max) throws Exception {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(eq("ip:1.2.3.4:" + uri), eq(max), eq(60))).thenReturn(true, false);
        RateLimitingFilter f = filtro(rl);
        assertThat(llamar(f, "POST", uri).getStatus()).isEqualTo(200);
        MockHttpServletResponse res = llamar(f, "POST", uri);
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(res.getContentAsString()).contains("Demasiados intentos");
    }

    @Test
    void verificarCorreoNegocio_429AlAgotarCupo() throws Exception {
        verificarPost("/api/auth/verificar-correo-negocio", 5);
    }

    @Test
    void verifyRegistration_429AlAgotarCupo() throws Exception {
        verificarPost("/api/auth/verify-registration", 5);
    }

    @Test
    void seleccionarEmpresa_429AlAgotarCupo() throws Exception {
        verificarPost("/api/auth/seleccionar-empresa", 10);
    }

    @Test
    void clerkSync_429AlAgotarCupo() throws Exception {
        verificarPost("/api/auth/clerk-sync", 10);
    }

    @Test
    void deleteCarritoAbandonado_bucketPorPrefijoY429() throws Exception {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(eq("ip:1.2.3.4:DELETE:/api/cart/abandoned/"), eq(20), eq(60))).thenReturn(true, false);
        RateLimitingFilter f = filtro(rl);
        assertThat(llamar(f, "DELETE", "/api/cart/abandoned/1").getStatus()).isEqualTo(200);
        MockHttpServletResponse res = llamar(f, "DELETE", "/api/cart/abandoned/2");
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(res.getContentAsString()).contains("Demasiados intentos");
    }

    @Test
    void deleteSesionAsistente_bucketPorPrefijoY429() throws Exception {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(eq("ip:1.2.3.4:DELETE:/api/public/shopping-assistant/session/"), eq(20), eq(60)))
            .thenReturn(true, false);
        RateLimitingFilter f = filtro(rl);
        assertThat(llamar(f, "DELETE", "/api/public/shopping-assistant/session/abc").getStatus()).isEqualTo(200);
        MockHttpServletResponse res = llamar(f, "DELETE", "/api/public/shopping-assistant/session/xyz");
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(res.getContentAsString()).contains("Demasiados intentos");
    }

    @Test
    void getServiciosFotos_200DentroDelLimiteY429AlAgotar() throws Exception {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(eq("ip:1.2.3.4:GET:/api/servicios/fotos"), eq(60), eq(60))).thenReturn(true, false);
        RateLimitingFilter f = filtro(rl);
        assertThat(llamar(f, "GET", "/api/servicios/fotos/test.jpg").getStatus()).isEqualTo(200);
        assertThat(llamar(f, "GET", "/api/servicios/fotos/test.jpg").getStatus()).isEqualTo(429);
    }

    @Test
    void getOtrasRutasPublicas_pasosDentroDelLimite() throws Exception {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(anyString(), anyInt(), anyInt())).thenReturn(true);
        RateLimitingFilter f = filtro(rl);
        assertThat(llamar(f, "GET", "/api/testimonios").getStatus()).isEqualTo(200);
        assertThat(llamar(f, "GET", "/api/cart/abandoned").getStatus()).isEqualTo(200);
        assertThat(llamar(f, "GET", "/api/cotizaciones/publica").getStatus()).isEqualTo(200);
        assertThat(llamar(f, "GET", "/api/homepage/publico").getStatus()).isEqualTo(200);
        assertThat(llamar(f, "GET", "/api/planes").getStatus()).isEqualTo(200);
        assertThat(llamar(f, "GET", "/api/billing/planes").getStatus()).isEqualTo(200);
        verify(rl).tryAcquire(eq("ip:1.2.3.4:GET:/api/testimonios"), eq(60), eq(60));
        verify(rl).tryAcquire(eq("ip:1.2.3.4:GET:/api/cart/abandoned"), eq(30), eq(60));
        verify(rl).tryAcquire(eq("ip:1.2.3.4:GET:/api/cotizaciones/publica"), eq(30), eq(60));
        verify(rl).tryAcquire(eq("ip:1.2.3.4:GET:/api/homepage/publico"), eq(60), eq(60));
        verify(rl).tryAcquire(eq("ip:1.2.3.4:GET:/api/billing/planes"), eq(60), eq(60));
        verify(rl).tryAcquire(eq("ip:1.2.3.4:GET:/api/planes"), eq(60), eq(60));
    }
}
