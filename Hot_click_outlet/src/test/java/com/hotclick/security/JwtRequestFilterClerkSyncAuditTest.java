package com.hotclick.security;

import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.SecurityDetectionService;
import io.jsonwebtoken.UnsupportedJwtException;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("JwtRequestFilter — el token de Clerk en clerk-sync no se audita como token propio rechazado (H-112)")
class JwtRequestFilterClerkSyncAuditTest {

    private SecurityAuditService auditService;
    private SecurityDetectionService detectionService;
    private JwtRequestFilter filter;
    private FilterChain chain;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        JwtUtil jwtUtil = mock(JwtUtil.class);
        when(jwtUtil.extractUsername("tok-externo")).thenThrow(new UnsupportedJwtException("no es un token propio"));
        auditService = mock(SecurityAuditService.class);
        detectionService = mock(SecurityDetectionService.class);
        chain = mock(FilterChain.class);
        filter = new JwtRequestFilter();
        ReflectionTestUtils.setField(filter, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(filter, "auditService", auditService);
        ReflectionTestUtils.setField(filter, "detectionService", detectionService);
    }

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    private void pasar(String metodo, String ruta) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest(metodo, ruta);
        req.addHeader("Authorization", "Bearer tok-externo");
        filter.doFilter(req, new MockHttpServletResponse(), chain);
        verify(chain).doFilter(any(), any());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("POST /api/auth/clerk-sync: no audita ni cuenta para detección, y sigue la cadena")
    void clerkSyncNoAudita() throws Exception {
        pasar("POST", "/api/auth/clerk-sync");
        verify(auditService, never()).logTokenRejected(any(), any(), any(), any());
        verify(detectionService, never()).recordInvalidJwt(any());
    }

    @Test
    @DisplayName("otra ruta con token ilegible: se audita TOKEN_REJECTED igual que antes")
    void otraRutaSiAudita() throws Exception {
        pasar("GET", "/api/empresa/equipo");
        verify(auditService).logTokenRejected(any(), any(), anyString(), eq("UnsupportedJwtException"));
        verify(detectionService).recordInvalidJwt(any());
    }

    @Test
    @DisplayName("GET a clerk-sync (método distinto) sí se audita")
    void clerkSyncOtroMetodoSiAudita() throws Exception {
        pasar("GET", "/api/auth/clerk-sync");
        verify(auditService).logTokenRejected(any(), any(), anyString(), eq("UnsupportedJwtException"));
    }
}
