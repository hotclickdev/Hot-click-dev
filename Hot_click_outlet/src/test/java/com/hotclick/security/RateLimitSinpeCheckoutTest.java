package com.hotclick.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** El checkout SINPE con sesión tiene el mismo tope por IP que los demás checkouts: 3 por 60 s, luego 429. */
class RateLimitSinpeCheckoutTest {

    private static final String RUTA = "/api/sinpe/checkout";

    /** Limitador de ventana fija en memoria: true mientras el contador de la clave no pase el máximo. */
    private static RateLimiter limitadorQueCuenta() {
        Map<String, Integer> cuentas = new ConcurrentHashMap<>();
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(anyString(), anyInt(), anyInt())).thenAnswer(inv ->
            cuentas.merge(inv.getArgument(0, String.class), 1, Integer::sum) <= inv.getArgument(1, Integer.class));
        return rl;
    }

    private static RateLimitingFilter filtro(RateLimiter rl, String ipCliente) {
        RateLimitingFilter f = new RateLimitingFilter();
        ClientIpResolver ip = mock(ClientIpResolver.class);
        when(ip.resolve(any())).thenReturn(ipCliente);
        ReflectionTestUtils.setField(f, "rateLimiter", rl);
        ReflectionTestUtils.setField(f, "clientIpResolver", ip);
        ReflectionTestUtils.setField(f, "auditService", mock(com.hotclick.service.SecurityAuditService.class));
        return f;
    }

    private static MockHttpServletResponse post(RateLimitingFilter f, String uri) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", uri);
        req.setRequestURI(uri);
        MockHttpServletResponse res = new MockHttpServletResponse();
        f.doFilter(req, res, new MockFilterChain());
        return res;
    }

    @Test
    void tresPorMinutoYElCuartoDa429() throws Exception {
        RateLimiter rl = limitadorQueCuenta();
        RateLimitingFilter f = filtro(rl, "1.2.3.4");

        for (int i = 0; i < 3; i++) assertThat(post(f, RUTA).getStatus()).isEqualTo(200);
        MockHttpServletResponse cuarto = post(f, RUTA);

        assertThat(cuarto.getStatus()).isEqualTo(429);
        assertThat(cuarto.getContentAsString(StandardCharsets.UTF_8))
            .isEqualTo("{\"success\":false,\"message\":\"Demasiados intentos. Esperá un momento antes de volver a intentar.\"}");
        verify(rl, times(4)).tryAcquire("ip:1.2.3.4:" + RUTA, 3, 60);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/api/sinpe/checkout/", "/api//sinpe//checkout", "/api/sinpe/%63heckout", "/api/sinpe/%2563heckout",
        "/api/sinpe/checkout;x", "/api/sinpe;a=b/checkout", "/api/sinpe/./checkout", "/api/x/../sinpe/checkout"
    })
    void lasVariantesDeLaRutaGastanElMismoCupo(String variante) throws Exception {
        RateLimitingFilter f = filtro(limitadorQueCuenta(), "1.2.3.4");

        for (int i = 0; i < 3; i++) assertThat(post(f, RUTA).getStatus()).isEqualTo(200);

        assertThat(post(f, variante).getStatus()).isEqualTo(429);
    }

    /** En IPv6 la llave es el /64, como en los demás topes: rotar direcciones del mismo prefijo no abre cupo. */
    @Test
    void ipv6DelMismoPrefijoCompartenCupo() throws Exception {
        RateLimiter rl = limitadorQueCuenta();
        RateLimitingFilter primera = filtro(rl, "2001:db8:aa:bb::1");
        for (int i = 0; i < 3; i++) assertThat(post(primera, RUTA).getStatus()).isEqualTo(200);

        assertThat(post(filtro(rl, "2001:db8:aa:bb:ffff::2"), RUTA).getStatus()).isEqualTo(429);
        assertThat(post(filtro(rl, "2001:db8:aa:cc::1"), RUTA).getStatus()).isEqualTo(200);
    }
}
