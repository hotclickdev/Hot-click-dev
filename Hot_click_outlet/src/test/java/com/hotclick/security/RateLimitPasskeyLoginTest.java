package com.hotclick.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Passkey en el login (público): /login/start y /login/finish tienen tope por IP (10 / 60 s, 429). */
class RateLimitPasskeyLoginTest {

    private static final String START  = "/api/auth/webauthn/login/start";
    private static final String FINISH = "/api/auth/webauthn/login/finish";

    private RateLimitingFilter filtro(RateLimiter rl) {
        RateLimitingFilter f = new RateLimitingFilter();
        ClientIpResolver ip = mock(ClientIpResolver.class);
        when(ip.resolve(any())).thenReturn("1.2.3.4");
        ReflectionTestUtils.setField(f, "rateLimiter", rl);
        ReflectionTestUtils.setField(f, "clientIpResolver", ip);
        ReflectionTestUtils.setField(f, "auditService", mock(com.hotclick.service.SecurityAuditService.class));
        return f;
    }

    private MockHttpServletResponse post(RateLimitingFilter f, String uri) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", uri);
        MockHttpServletResponse res = new MockHttpServletResponse();
        f.doFilter(req, res, new MockFilterChain());
        return res;
    }

    @Test
    void startYFinishTienenTopeDe10Por60sPorIp() throws Exception {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(anyString(), anyInt(), anyInt())).thenReturn(true);
        RateLimitingFilter f = filtro(rl);

        assertThat(post(f, START).getStatus()).isEqualTo(200);
        assertThat(post(f, FINISH).getStatus()).isEqualTo(200);

        verify(rl).tryAcquire("ip:1.2.3.4:" + START, 10, 60);
        verify(rl).tryAcquire("ip:1.2.3.4:" + FINISH, 10, 60);
    }

    @Test
    void agotadoDevuelve429YNoLlegaAlControlador() throws Exception {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(eq("ip:1.2.3.4:" + START), anyInt(), anyInt())).thenReturn(false);
        MockFilterChain cadena = mock(MockFilterChain.class);
        MockHttpServletResponse res = new MockHttpServletResponse();

        filtro(rl).doFilter(new MockHttpServletRequest("POST", START), res, cadena);

        assertThat(res.getStatus()).isEqualTo(429);
        verifyNoInteractions(cadena);
    }

    @Test
    void conBarraFinalOCodificadaCuentaEnElMismoBucket() throws Exception {
        RateLimiter rl = mock(RateLimiter.class);
        when(rl.tryAcquire(anyString(), anyInt(), anyInt())).thenReturn(true);
        RateLimitingFilter f = filtro(rl);

        post(f, "/api/auth/webauthn/login/%73tart");
        post(f, "/api/auth/webauthn//login/start");

        verify(rl, times(2)).tryAcquire("ip:1.2.3.4:" + START, 10, 60);
    }
}
