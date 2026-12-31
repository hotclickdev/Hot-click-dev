package com.hotclick.security;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.MalformedJwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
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
    private final com.hotclick.service.SecurityAuditService auditoria =
        mock(com.hotclick.service.SecurityAuditService.class);

    @BeforeEach
    void preparar() {
        ClientIpResolver ip = mock(ClientIpResolver.class);
        when(ip.resolve(any())).thenReturn("1.2.3.4");
        ReflectionTestUtils.setField(filtro, "rateLimiter", limiter);
        ReflectionTestUtils.setField(filtro, "clientIpResolver", ip);
        ReflectionTestUtils.setField(filtro, "auditService", auditoria);
        ReflectionTestUtils.setField(filtro, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(filtro, "catalogoDiaMax", 100);
        when(limiter.tryAcquire(anyString(), anyInt(), anyInt())).thenReturn(true);
    }

    private int llamar(String uri, String autorizacion) throws Exception {
        return pedir("GET", uri, autorizacion).getStatus();
    }

    private MockHttpServletResponse pedir(String metodo, String uri, String autorizacion) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest(metodo, uri);
        if (autorizacion != null) req.addHeader("Authorization", autorizacion);
        MockHttpServletResponse res = new MockHttpServletResponse();
        filtro.doFilter(req, res, new MockFilterChain());
        return res;
    }

    private void tokenVencido() {
        when(jwtUtil.extractUsername("vencido")).thenThrow(new ExpiredJwtException(null, null, "x"));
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
    void tokenRevocado_noExime() throws Exception {
        com.hotclick.service.TokenRevocadoService revocados = mock(com.hotclick.service.TokenRevocadoService.class);
        ReflectionTestUtils.setField(filtro, "tokenRevocadoService", revocados);
        when(jwtUtil.extractUsername("cerrado")).thenReturn("persona@ejemplo.test");
        when(jwtUtil.extractJti("cerrado")).thenReturn("jti-1");
        when(revocados.estaRevocado("jti-1")).thenReturn(true);
        assertThat(llamar("/api/productos", "Bearer cerrado")).isEqualTo(200);
        agotarDia();
        assertThat(llamar("/api/productos", "Bearer cerrado")).isEqualTo(401);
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

    @Test
    void tokenVencido_conCupo_pasaComoLecturaPublica() throws Exception {
        tokenVencido();
        assertThat(llamar("/api/productos", "Bearer vencido")).isEqualTo(200);
    }

    @Test
    void tokenVencido_sinCupo_401ParaRenovar() throws Exception {
        tokenVencido();
        agotarDia();
        assertThat(llamar("/api/productos", "Bearer vencido")).isEqualTo(401);
    }

    @Test
    void tokensTemporales_cuentanComoSinSesion() throws Exception {
        when(jwtUtil.extractUsername(anyString())).thenReturn("persona@ejemplo.test");
        when(jwtUtil.isTempToken("dosfa")).thenReturn(true);
        when(jwtUtil.isEmpresaSelectionToken("eleccion")).thenReturn(true);
        agotarDia();
        assertThat(llamar("/api/productos", "Bearer dosfa")).isEqualTo(429);
        assertThat(llamar("/api/productos", "Bearer eleccion")).isEqualTo(429);
    }

    @Test
    void rutasProtegidas_noCuentanElDia() throws Exception {
        agotarDia();
        for (String ruta : new String[] {"/api/productos/admin/todos", "/api/productos/pos/categorias",
                "/api/productos/5/kardex", "/api/productos/fondo-blanco/estado"}) {
            assertThat(llamar(ruta, null)).as(ruta).isEqualTo(200);
        }
        verify(limiter, never()).tryAcquire(eq(BUCKET_DIA), anyInt(), anyInt());
    }

    @Test
    void headYOcasiones_cuentanElDia() throws Exception {
        agotarDia();
        assertThat(pedir("HEAD", "/api/productos/5", null).getStatus()).isEqualTo(429);
        assertThat(llamar("/api/public/ocasiones/navidad/productos", null)).isEqualTo(429);
    }

    @Test
    void rechazosRepetidos_unaSolaAuditoriaYRetryAfter() throws Exception {
        agotarDia();
        when(limiter.segundosParaReinicio(BUCKET_DIA, 86_400)).thenReturn(120L);
        assertThat(pedir("GET", "/api/productos", null).getHeader("Retry-After")).isEqualTo("120");
        assertThat(llamar("/api/productos", null)).isEqualTo(429);
        verify(auditoria, times(1)).logRateLimitTriggered(anyString(), anyString());
    }

    @Test
    void porDefecto_elTopeEstaApagado() throws Exception {
        Value valor = RateLimitingFilter.class.getDeclaredField("catalogoDiaMax").getAnnotation(Value.class);
        assertThat(valor.value()).isEqualTo("${hotclick.ratelimit.catalogo-dia.max:0}");
    }
}
