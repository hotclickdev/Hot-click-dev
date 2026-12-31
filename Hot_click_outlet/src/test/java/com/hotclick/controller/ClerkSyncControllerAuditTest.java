package com.hotclick.controller;

import com.hotclick.service.ClerkTokenService;
import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.SecurityDetectionService;
import com.hotclick.service.auth.ClerkSyncService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** H-112: el rechazo del token externo de Clerk se audita en el propio endpoint (datos ficticios). */
@ExtendWith(MockitoExtension.class)
class ClerkSyncControllerAuditTest {

    private static final String RUTA = "/api/auth/clerk-sync";
    private static final String IP = "192.0.2.10";
    private static final String UA = "agente-de-prueba";

    @Mock private ClerkTokenService clerkTokenService;
    @Mock private ClerkSyncService clerkSyncService;
    @Mock private SecurityAuditService auditService;
    @Mock private SecurityDetectionService detectionService;
    @InjectMocks private ClerkSyncController controller;

    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("POST", RUTA);
        request.setServletPath(RUTA);
        request.setRemoteAddr(IP);
        request.addHeader("User-Agent", UA);
    }

    @Test
    @DisplayName("Token inválido → 401, se audita el rechazo y se cuenta por IP")
    void tokenInvalidoSeAudita() {
        when(clerkTokenService.isConfigured()).thenReturn(true);
        when(clerkTokenService.verify(anyString())).thenThrow(new BadJwtException("firma inválida"));

        var resp = controller.clerkSync("Bearer basura", null, request);

        assertThat(resp.getStatusCode().value()).isEqualTo(401);
        verify(auditService).logTokenRejected(IP, UA, RUTA, "BadJwtException");
        verify(detectionService).recordInvalidJwt(IP);
    }

    @Test
    @DisplayName("Si la auditoría falla, la respuesta sigue siendo 401")
    void falloDeAuditoriaNoRompeRespuesta() {
        when(clerkTokenService.isConfigured()).thenReturn(true);
        when(clerkTokenService.verify(anyString())).thenThrow(new BadJwtException("expirado"));
        doThrow(new RuntimeException("db caída")).when(auditService)
            .logTokenRejected(anyString(), anyString(), anyString(), anyString());

        var resp = controller.clerkSync("Bearer basura", null, request);

        assertThat(resp.getStatusCode().value()).isEqualTo(401);
    }

    @Test
    @DisplayName("Token válido → no se audita nada")
    void tokenValidoNoAudita() {
        when(clerkTokenService.isConfigured()).thenReturn(true);
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none")
            .claim("sub", "user_fict1").claim("email", "cliente@test.cr").claim("email_verified", true).build();
        when(clerkTokenService.verify(anyString())).thenReturn(jwt);
        when(clerkSyncService.sync(anyString(), anyString(), anyString(), anyString(), anyString(), anyBoolean()))
            .thenReturn(null);

        var resp = controller.clerkSync("Bearer valido", Map.of(), request);

        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        verifyNoInteractions(auditService, detectionService);
    }

    @Test
    @DisplayName("Sin cabecera Bearer → 401 sin auditar (igual que el filtro: sin token no hay rechazo)")
    void sinBearerNoAudita() {
        var resp = controller.clerkSync(null, null, request);

        assertThat(resp.getStatusCode().value()).isEqualTo(401);
        verifyNoInteractions(auditService, detectionService, clerkTokenService);
    }
}
