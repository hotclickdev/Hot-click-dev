package com.hotclick.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Tope por IP de las rutas públicas nuevas: POST /api/consentimiento, cancelación de pago invitado
 *  (un bucket por IP + prefijo) y GET de status de pago / testimonios (HEAD comparte el bucket de GET). */
class RateLimitTopesPublicosTest {

    private RateLimitingFilter filtro(RateLimiter rl) {
        RateLimitingFilter f = new RateLimitingFilter();
        ClientIpResolver ip = mock(ClientIpResolver.class);
        when(ip.resolve(any())).thenReturn("1.2.3.4");
        ReflectionTestUtils.setField(f, "rateLimiter", rl);
        ReflectionTestUtils.setField(f, "clientIpResolver", ip);
        ReflectionTestUtils.setField(f, "auditService", mock(com.hotclick.service.SecurityAuditService.class));
        return f;
    }

    private int llamar(RateLimitingFilter f, String metodo, String uri) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest(metodo, uri);
        MockHttpServletResponse res = new MockHttpServletResponse();
        f.doFilter(req, res, new MockFilterChain());
        return res.getStatus();
    }

    @Test
    void consentimiento_429AlAgotarCupo() throws Exception {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(eq("ip:1.2.3.4:/api/consentimiento"), eq(10), eq(60))).thenReturn(false);
        assertThat(llamar(filtro(rl), "POST", "/api/consentimiento")).isEqualTo(429);
    }

    @Test
    void cancelPagoInvitado_bucketPorPrefijoSinImportarElNumeroPedido() throws Exception {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(anyString(), anyInt(), anyInt())).thenReturn(true);
        RateLimitingFilter f = filtro(rl);
        assertThat(llamar(f, "POST", "/api/payments/guest/cancel/PED-1")).isEqualTo(200);
        assertThat(llamar(f, "POST", "/api/payments/guest/cancel/PED-2")).isEqualTo(200);
        verify(rl, times(2)).tryAcquire(eq("ip:1.2.3.4:/api/payments/guest/cancel"), eq(10), eq(60));
    }

    @Test
    void cancelPagoInvitado_429AlAgotarCupo() throws Exception {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(eq("ip:1.2.3.4:/api/payments/guest/cancel"), anyInt(), anyInt())).thenReturn(false);
        assertThat(llamar(filtro(rl), "POST", "/api/payments/guest/cancel/PED-9")).isEqualTo(429);
    }

    @Test
    void paymentsStatus_429AlAgotarCupoYHeadComparteBucket() throws Exception {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(eq("ip:1.2.3.4:GET:/api/payments/status"), eq(30), eq(60))).thenReturn(false);
        assertThat(llamar(filtro(rl), "GET", "/api/payments/status")).isEqualTo(429);
        assertThat(llamar(filtro(rl), "HEAD", "/api/payments/status")).isEqualTo(429);
    }

    @Test
    void testimonios_429AlAgotarCupo() throws Exception {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(eq("ip:1.2.3.4:GET:/api/testimonios"), eq(60), eq(60))).thenReturn(false);
        assertThat(llamar(filtro(rl), "GET", "/api/testimonios")).isEqualTo(429);
    }
}
