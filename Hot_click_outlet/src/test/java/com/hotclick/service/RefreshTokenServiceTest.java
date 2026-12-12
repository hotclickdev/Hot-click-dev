package com.hotclick.service;

import com.hotclick.model.RefreshToken;
import com.hotclick.model.Usuario;
import com.hotclick.repository.RefreshTokenRepository;
import com.hotclick.security.SecurityEventSeverity;
import com.hotclick.security.SecurityEventType;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("RefreshTokenService — unit tests")
class RefreshTokenServiceTest {

    @Mock  private RefreshTokenRepository repo;
    @Mock  private SecurityAuditService auditService;
    @InjectMocks private RefreshTokenService service;

    private Usuario testUser;

    @BeforeEach
    void setUp() {
        testUser = new Usuario();
        testUser.setId(1L);
        testUser.setCorreo("user@hotclick.cr");
    }

    @Test
    @DisplayName("crear → persiste hash SHA-256 (no el valor en claro) y ya no cierra las otras sesiones (H-41)")
    void crear_storesSha256HashNotPlaintext() {
        when(repo.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        RefreshToken saved = service.crear(testUser);

        verify(repo, never()).revokeAllByUsuario(any(), any());
        assertThat(saved.getRawToken()).isNotBlank();
        assertThat(saved.getToken()).isEqualTo(RefreshTokenService.hashToken(saved.getRawToken()));
        assertThat(saved.getToken()).isNotEqualTo(saved.getRawToken());
        assertThat(saved.getToken()).hasSize(64);
        assertThat(saved.getUsuario()).isEqualTo(testUser);
        assertThat(saved.getExpiresAt()).isAfter(LocalDateTime.now().plusDays(29));
    }

    @Test
    @DisplayName("crear → raw token UUID es único en cada llamada")
    void crear_rawTokenIsUnique() {
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RefreshToken rt1 = service.crear(testUser);
        RefreshToken rt2 = service.crear(testUser);

        assertThat(rt1.getRawToken()).isNotEqualTo(rt2.getRawToken());
        assertThat(rt1.getToken()).isNotEqualTo(rt2.getToken());
    }

    @Test
    @DisplayName("validar → busca por hash y retorna token válido")
    void validar_validToken_returnsToken() {
        String raw = "tok-ok";
        RefreshToken rt = buildValidToken(raw);
        when(repo.findByToken(RefreshTokenService.hashToken(raw))).thenReturn(Optional.of(rt));

        RefreshToken result = service.validar(raw);

        assertThat(result.getToken()).isEqualTo(RefreshTokenService.hashToken(raw));
    }

    @Test
    @DisplayName("validar → lanza excepción cuando token no existe")
    void validar_notFound_throws() {
        when(repo.findByToken(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.validar("ghost"))
            .isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("validar → lanza excepción cuando token está expirado")
    void validar_expiredToken_throws() {
        String raw = "expired";
        RefreshToken rt = buildValidToken(raw);
        rt.setExpiresAt(LocalDateTime.now().minusDays(1));
        when(repo.findByToken(RefreshTokenService.hashToken(raw))).thenReturn(Optional.of(rt));

        assertThatThrownBy(() -> service.validar(raw))
            .isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("validar → lanza excepción cuando token está revocado")
    void validar_revokedToken_throws() {
        String raw = "revoked";
        RefreshToken rt = buildValidToken(raw);
        rt.setRevokedAt(LocalDateTime.now().minusHours(1));
        when(repo.findByToken(RefreshTokenService.hashToken(raw))).thenReturn(Optional.of(rt));

        assertThatThrownBy(() -> service.validar(raw))
            .isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("rotar → revoca el usado, emite uno nuevo con hash distinto")
    void rotar_revokesUsedAndIssuesNew() {
        String raw = "current-raw";
        RefreshToken current = buildValidToken(raw);
        when(repo.findByToken(RefreshTokenService.hashToken(raw))).thenReturn(Optional.of(current));
        when(repo.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        RefreshToken next = service.rotar(raw, null);

        assertThat(current.getRevokedAt()).isNotNull();
        assertThat(next.getRawToken()).isNotBlank().isNotEqualTo(raw);
        assertThat(next.getToken()).isEqualTo(RefreshTokenService.hashToken(next.getRawToken()));
        verify(repo, never()).revokeAllByUsuario(eq(testUser), any());
    }

    @Test
    @DisplayName("rotar → reuso de revocado no expirado revoca familia y audita")
    void rotar_reusedRevoked_revokesFamilyAndAudits() {
        String raw = "stolen-reuse";
        RefreshToken revoked = buildValidToken(raw);
        revoked.setRevokedAt(LocalDateTime.now().minusMinutes(5));
        when(repo.findByToken(RefreshTokenService.hashToken(raw))).thenReturn(Optional.of(revoked));

        assertThatThrownBy(() -> service.rotar(raw, mock(HttpServletRequest.class)))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("inválida");

        verify(repo).revokeAllByUsuario(eq(testUser), any(LocalDateTime.class));
        verify(auditService).log(
            eq(SecurityEventType.TOKEN_REJECTED),
            eq(SecurityEventSeverity.HIGH),
            eq(1L),
            eq("user@hotclick.cr"),
            any(),
            any(),
            eq("/api/auth/refresh"),
            argThat((Map<String, Object> meta) -> "refresh_token_reuse".equals(meta.get("reason")))
        );
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("revocar → establece revokedAt buscando por hash")
    void revocar_setsRevokedAt() {
        String raw = "tok-to-revoke";
        RefreshToken rt = buildValidToken(raw);
        when(repo.findByToken(RefreshTokenService.hashToken(raw))).thenReturn(Optional.of(rt));
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.revocar(raw);

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(repo).save(captor.capture());
        assertThat(captor.getValue().getRevokedAt()).isNotNull();
    }

    @Test
    @DisplayName("revocar → token inexistente no lanza excepción")
    void revocar_tokenNotFound_doesNothing() {
        when(repo.findByToken(anyString())).thenReturn(Optional.empty());

        assertThatCode(() -> service.revocar("nonexistent")).doesNotThrowAnyException();
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("H-41: 6.º dispositivo → se cierra solo la sesión más vieja, con motivo LIMITE_DISPOSITIVOS")
    void crear_sextoDispositivo_cierraSoloLaMasVieja() {
        List<RefreshToken> activas = cincoActivas();
        when(repo.findActivasByUsuario(eq(testUser), any(LocalDateTime.class))).thenReturn(activas);
        when(repo.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        RefreshToken nueva = service.crear(testUser);

        assertThat(activas.get(0).getRevokedAt()).isNotNull();
        assertThat(activas.get(0).getMotivoRevocacion()).isEqualTo(RefreshTokenService.MOTIVO_LIMITE);
        assertThat(activas.subList(1, 5)).allSatisfy(rt -> assertThat(rt.isRevoked()).isFalse());
        assertThat(nueva.getRawToken()).isNotBlank();
        verify(repo, never()).revokeAllByUsuario(any(), any());
    }

    @Test
    @DisplayName("H-41: con 4 sesiones abiertas, la 5.ª entra sin cerrar ninguna")
    void crear_quintoDispositivo_noCierraNada() {
        List<RefreshToken> activas = new ArrayList<>(cincoActivas().subList(0, 4));
        when(repo.findActivasByUsuario(eq(testUser), any(LocalDateTime.class))).thenReturn(activas);
        when(repo.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        service.crear(testUser, 9L);

        assertThat(activas).allSatisfy(rt -> assertThat(rt.isRevoked()).isFalse());
        verify(repo, times(1)).save(any(RefreshToken.class)); // solo la nueva
    }

    @Test
    @DisplayName("H-41: refresh de una sesión cerrada por el límite → aviso «otro dispositivo», sin alarma ni revocar todo")
    void rotar_cerradaPorLimite_avisaSinAlarma() {
        String raw = "desplazada";
        RefreshToken rt = buildValidToken(raw);
        rt.setRevokedAt(LocalDateTime.now().minusMinutes(2));
        rt.setMotivoRevocacion(RefreshTokenService.MOTIVO_LIMITE);
        when(repo.findByToken(RefreshTokenService.hashToken(raw))).thenReturn(Optional.of(rt));

        assertThatThrownBy(() -> service.rotar(raw, mock(HttpServletRequest.class)))
            .isInstanceOf(RefreshTokenService.SesionCerradaPorOtroDispositivoException.class)
            .hasMessageContaining("otro dispositivo");

        verify(repo, never()).revokeAllByUsuario(any(), any());
        verifyNoInteractions(auditService);
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("reuso de un token ROTADO sigue revocando toda la familia y auditando")
    void rotar_reusoDeRotado_sigueRevocandoTodo() {
        String raw = "rotado-robado";
        RefreshToken rt = buildValidToken(raw);
        rt.setRevokedAt(LocalDateTime.now().minusMinutes(1));
        rt.setMotivoRevocacion(RefreshTokenService.MOTIVO_ROTADO);
        when(repo.findByToken(RefreshTokenService.hashToken(raw))).thenReturn(Optional.of(rt));

        assertThatThrownBy(() -> service.rotar(raw, mock(HttpServletRequest.class)))
            .isInstanceOf(IllegalStateException.class)
            .isNotInstanceOf(RefreshTokenService.SesionCerradaPorOtroDispositivoException.class);

        verify(repo).revokeAllByUsuario(eq(testUser), any(LocalDateTime.class));
        verify(auditService).log(any(), eq(SecurityEventSeverity.HIGH), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("H-41: cerrar sesión revoca solo esa sesión (motivo LOGOUT), nunca las de otros dispositivos")
    void revocar_logoutIndividual() {
        String raw = "este-dispositivo";
        RefreshToken rt = buildValidToken(raw);
        when(repo.findByToken(RefreshTokenService.hashToken(raw))).thenReturn(Optional.of(rt));
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.revocar(raw);

        assertThat(rt.getMotivoRevocacion()).isEqualTo(RefreshTokenService.MOTIVO_LOGOUT);
        verify(repo, never()).revokeAllByUsuario(any(), any());
        verify(repo, never()).findActivasByUsuario(any(), any());
    }

    @Test
    @DisplayName("rotar → el token usado queda con motivo ROTADO")
    void rotar_marcaMotivoRotado() {
        String raw = "a-rotar";
        RefreshToken current = buildValidToken(raw);
        when(repo.findByToken(RefreshTokenService.hashToken(raw))).thenReturn(Optional.of(current));
        when(repo.save(any(RefreshToken.class))).thenAnswer(inv -> inv.getArgument(0));

        service.rotar(raw, null);

        assertThat(current.getMotivoRevocacion()).isEqualTo(RefreshTokenService.MOTIVO_ROTADO);
    }

    private List<RefreshToken> cincoActivas() {
        List<RefreshToken> l = new ArrayList<>();
        for (int i = 0; i < RefreshTokenService.MAX_SESIONES; i++) {
            RefreshToken rt = buildValidToken("disp-" + i);
            rt.setId((long) (i + 1));
            l.add(rt);
        }
        return l;
    }

    @Test
    @DisplayName("hashToken → hex SHA-256 estable de 64 chars")
    void hashToken_isStableSha256Hex() {
        String a = RefreshTokenService.hashToken("abc");
        String b = RefreshTokenService.hashToken("abc");
        assertThat(a).isEqualTo(b).hasSize(64).matches("[0-9a-f]{64}");
        assertThat(RefreshTokenService.hashToken("abd")).isNotEqualTo(a);
    }

    private RefreshToken buildValidToken(String raw) {
        RefreshToken rt = new RefreshToken();
        rt.setToken(RefreshTokenService.hashToken(raw));
        rt.setRawToken(raw);
        rt.setUsuario(testUser);
        rt.setExpiresAt(LocalDateTime.now().plusDays(30));
        return rt;
    }
}
