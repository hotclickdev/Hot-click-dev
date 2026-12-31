package com.hotclick.security;

import io.jsonwebtoken.MalformedJwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Tope por día y por IP de las lecturas del catálogo sin sesión; apagado mientras el máximo sea 0. */
class RateLimitCatalogoDiarioTest {

    private static final String BUCKET_DIA = "ip:1.2.3.4:GET:dia:catalogo";

    private final RateLimiter limiter = mock(RateLimiter.class);
    private final JwtUtil jwtUtil = mock(JwtUtil.class);
    private final RateLimitingFilter filtro = new RateLimitingFilter();

    @BeforeEach
    void preparar() {
        ClientIpResolver ip = mock(ClientIpResolver.class);
        when(ip.resolve(any())).thenReturn("1.2.3.4");
        ReflectionTestUtils.setField(filtro, "rateLimiter", limiter);
        ReflectionTestUtils.setField(filtro, "clientIpResolver", ip);
        ReflectionTestUtils.setField(filtro, "auditService", mock(com.hotclick.service.SecurityAuditService.class));
        ReflectionTestUtils.setField(filtro, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(filtro, "catalogoDiaMax", 100);
        when(limiter.tryAcquire(anyString(), anyInt(), anyInt())).thenReturn(true);
    }

    private int llamar(String uri, String autorizacion) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", uri);
        if (autorizacion != null) req.addHeader("Authorization", autorizacion);
        MockHttpServletResponse res = new MockHttpServletResponse();
        filtro.doFilter(req, res, new MockFilterChain());
        return res.getStatus();
    }

    private void agotarDia() {
        when(limiter.tryAcquire(eq(BUCKET_DIA), eq(100), eq(86_400))).thenReturn(false);
    }

    @Test
    void sinSesion_429AlAgotarElDia() throws Exception {
        agotarDia();
        assertThat(llamar("/api/productos", null)).isEqualTo(429);
        assertThat(llamar("/api/tienda/demo/productos", null)).isEqualTo(429);
        assertThat(llamar("/api/marketplace/productos/7", null)).isEqualTo(429);
    }

    @Test
    void tokenInvalido_cuentaComoSinSesion() throws Exception {
        when(jwtUtil.extractUsername("falso")).thenThrow(new MalformedJwtException("x"));
        agotarDia();
        assertThat(llamar("/api/productos", "Bearer falso")).isEqualTo(429);
    }

    @Test
    void tokenValido_noCuentaElDia() throws Exception {
        when(jwtUtil.extractUsername("bueno")).thenReturn("persona@ejemplo.test");
        agotarDia();
        assertThat(llamar("/api/productos", "Bearer bueno")).isEqualTo(200);
        verify(limiter, never()).tryAcquire(eq(BUCKET_DIA), anyInt(), anyInt());
    }

    @Test
    void fueraDelCatalogo_noCuentaElDia() throws Exception {
        assertThat(llamar("/api/categorias", null)).isEqualTo(200);
        assertThat(llamar("/api/marketplace/productos/7/stock-stream", null)).isEqualTo(200);
        verify(limiter, never()).tryAcquire(eq(BUCKET_DIA), anyInt(), anyInt());
    }

    @Test
    void apagado_noCuentaElDia() throws Exception {
        ReflectionTestUtils.setField(filtro, "catalogoDiaMax", 0);
        assertThat(llamar("/api/productos", null)).isEqualTo(200);
        verify(limiter, never()).tryAcquire(eq(BUCKET_DIA), anyInt(), anyInt());
    }
}
