package com.hotclick.service;

import com.hotclick.model.RefreshToken;
import com.hotclick.model.Usuario;
import com.hotclick.repository.RefreshTokenRepository;
import com.hotclick.security.SecurityEventSeverity;
import com.hotclick.security.SecurityEventType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Seguimiento de #780: el cierre por límite de dispositivos queda en el log de auditoría (severidad LOW → INFO). */
@ExtendWith(MockitoExtension.class)
class RefreshTokenAuditLimiteTest {

    @Mock private RefreshTokenRepository repo;
    @Mock private SecurityAuditService auditService;
    @InjectMocks private RefreshTokenService service;

    private Usuario usuario() {
        Usuario u = new Usuario();
        u.setId(9L);
        u.setCorreo("nueve@hotclick.cr");
        return u;
    }

    private List<RefreshToken> activas(int n) {
        List<RefreshToken> l = new ArrayList<>();
        for (long i = 1; i <= n; i++) {
            RefreshToken rt = new RefreshToken();
            rt.setId(i);
            rt.setExpiresAt(LocalDateTime.now().plusDays(10));
            l.add(rt);
        }
        return l;
    }

    @Test
    void alSuperarElLimiteSeAuditaUnEventoInformativo() {
        Usuario u = usuario();
        when(repo.findActivasByUsuario(eq(u), any())).thenReturn(activas(RefreshTokenService.MAX_SESIONES));
        when(repo.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        service.crear(u);

        verify(repo).revocarPorIds(eq(List.of(1L)), eq(RefreshTokenService.MOTIVO_LIMITE), any());
        verify(auditService).log(eq(SecurityEventType.LOGOUT), eq(SecurityEventSeverity.LOW), eq(9L),
            eq("nueve@hotclick.cr"), any(), any(), any(),
            eq(Map.of("reason", RefreshTokenService.MOTIVO_LIMITE, "sesionesCerradas", 1)));
    }

    @Test
    void sinSuperarElLimiteNoSeAudita() {
        Usuario u = usuario();
        when(repo.findActivasByUsuario(eq(u), any())).thenReturn(activas(2));
        when(repo.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        service.crear(u);

        verify(repo, never()).revocarPorIds(any(), any(), any());
        verifyNoInteractions(auditService);
    }

    @Test
    void unFalloDeAuditoriaNoBloqueaElInicioDeSesion() {
        Usuario u = usuario();
        when(repo.findActivasByUsuario(eq(u), any())).thenReturn(activas(RefreshTokenService.MAX_SESIONES));
        when(repo.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new IllegalStateException("audit caído")).when(auditService)
            .log(any(), any(), any(), any(), any(), any(), any(), any());

        assertThatCode(() -> assertThat(service.crear(u).getRawToken()).isNotBlank()).doesNotThrowAnyException();
    }
}
