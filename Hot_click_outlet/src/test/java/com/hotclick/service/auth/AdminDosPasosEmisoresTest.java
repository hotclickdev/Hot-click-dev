package com.hotclick.service.auth;

import com.hotclick.dto.RegistroEmpresaDTO;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.dto.UpgradeEmprendedorDTO;
import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.EmprendedorRegistroService;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.UsuarioService;
import com.hotclick.service.WebAuthnService;
import com.hotclick.utils.Constants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * H1 (revisión PR 2FA ADMIN): todo emisor de tokens con sesión previa pasa por {@link AdminDosPasosPolicy#cortarSiExige}.
 * Si la política corta: 401, sin access token, sin refresh nuevo y sin tocar datos. Con el interruptor apagado
 * (política real por defecto) el flujo sigue igual y la política no consulta nada.
 */
@DisplayName("2FA ADMIN obligatorio — emisores de tokens con sesión previa")
class AdminDosPasosEmisoresTest {

    private static final ResponseEntity<ResponseDTO> CORTE =
        ResponseEntity.status(401).body(ResponseDTO.error(AdminDosPasosPolicy.MSG_SESION));

    private final Usuario admin = admin();
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final HttpServletResponse response = mock(HttpServletResponse.class);
    private final AuthSupport authSupport = mock(AuthSupport.class);
    private final JwtUtil jwtUtil = mock(JwtUtil.class);
    private final RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
    private final MiembroEmpresaRepository miembros = mock(MiembroEmpresaRepository.class);
    private final EmpresaRepository empresas = mock(EmpresaRepository.class);
    private final UsuarioService usuarioService = mock(UsuarioService.class);

    /** Política que corta (simula interruptor encendido y ADMIN sin segundo factor). */
    private final AdminDosPasosPolicy corta = mock(AdminDosPasosPolicy.class);
    /** Política real, apagada por defecto, con sus dependencias vigiladas. */
    private final WebAuthnService webAuthnDePolitica = mock(WebAuthnService.class);
    private final RefreshTokenService refreshDePolitica = mock(RefreshTokenService.class);
    private final AdminDosPasosPolicy apagada = new AdminDosPasosPolicy();

    @BeforeEach
    void setUp() {
        when(corta.cortarSiExige(any(), any(), anyString())).thenReturn(CORTE);
        ReflectionTestUtils.setField(apagada, "webAuthnService", webAuthnDePolitica);
        ReflectionTestUtils.setField(apagada, "refreshTokenService", refreshDePolitica);
        when(authSupport.usuarioFromRequest(any())).thenReturn(admin);
    }

    // ── cambiar-negocio ─────────────────────────────────────────────────────

    private AuthTenantSwitchHandler tenant(AdminDosPasosPolicy policy) {
        AuthTenantSwitchHandler h = new AuthTenantSwitchHandler();
        ReflectionTestUtils.setField(h, "usuarioService", usuarioService);
        ReflectionTestUtils.setField(h, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(h, "refreshTokenService", refreshTokenService);
        ReflectionTestUtils.setField(h, "miembroEmpresaRepository", miembros);
        ReflectionTestUtils.setField(h, "empresaRepository", empresas);
        ReflectionTestUtils.setField(h, "authSupport", authSupport);
        ReflectionTestUtils.setField(h, "adminDosPasosPolicy", policy);
        return h;
    }

    @Test
    @DisplayName("cambiar-negocio: la política corta → 401, sin token ni refresh y sin leer membresías")
    void cambiarNegocioCorta() {
        ResponseEntity<?> r = tenant(corta).cambiarNegocio(Map.of("empresaId", 3L), request, response);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        verify(corta).cortarSiExige(admin, response, "cambiar-negocio");
        verifyNoInteractions(miembros, jwtUtil, refreshTokenService);
    }

    @Test
    @DisplayName("cambiar-negocio con el interruptor apagado: sigue igual (403 sin membresía) y la política no consulta")
    void cambiarNegocioApagado() {
        ResponseEntity<?> r = tenant(apagada).cambiarNegocio(Map.of("empresaId", 3L), request, response);

        assertThat(r.getStatusCode().value()).isEqualTo(403);
        verify(miembros).findByUsuarioIdAndEmpresaIdAndEstado(5L, 3L, 1);
        verifyNoInteractions(webAuthnDePolitica, refreshDePolitica);
    }

    // ── seleccionar-empresa ─────────────────────────────────────────────────

    private void seleccionPreparada() {
        when(jwtUtil.isEmpresaSelectionToken("temp")).thenReturn(true);
        when(jwtUtil.extractUserId("temp")).thenReturn(5L);
        when(usuarioService.buscarPorId(5L)).thenReturn(Optional.of(admin));
        when(miembros.findByUsuarioIdAndEmpresaIdAndEstado(5L, 3L, 1)).thenReturn(Optional.of(new MiembroEmpresa()));
        Empresa empresa = new Empresa();
        empresa.setId(3L);
        empresa.setSlug("tienda-ficticia");
        when(empresas.findById(3L)).thenReturn(Optional.of(empresa));
    }

    @Test
    @DisplayName("seleccionar-empresa: la política corta → 401, sin token ni refresh")
    void seleccionarEmpresaCorta() {
        seleccionPreparada();
        ResponseEntity<?> r = tenant(corta).seleccionarEmpresa(Map.of("tempToken", "temp", "empresaId", 3), response);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        verify(corta).cortarSiExige(admin, response, "seleccionar-empresa");
        verify(jwtUtil, never()).generateToken(anyString(), anyLong(), anyString(), any(), any());
        verifyNoInteractions(refreshTokenService);
    }

    @Test
    @DisplayName("seleccionar-empresa con el interruptor apagado: emite el token del negocio y la política no consulta")
    void seleccionarEmpresaApagado() {
        seleccionPreparada();
        tenant(apagada).seleccionarEmpresa(Map.of("tempToken", "temp", "empresaId", 3), response);

        verify(jwtUtil).generateToken(anyString(), anyLong(), any(), any(), any());
        verifyNoInteractions(webAuthnDePolitica, refreshDePolitica);
    }

    // ── nuevo-negocio ───────────────────────────────────────────────────────

    private AuthNuevoNegocioHandler nuevoNegocio(AdminDosPasosPolicy policy) {
        AuthNuevoNegocioHandler h = new AuthNuevoNegocioHandler();
        ReflectionTestUtils.setField(h, "miembroEmpresaRepository", miembros);
        ReflectionTestUtils.setField(h, "empresaRepository", empresas);
        ReflectionTestUtils.setField(h, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(h, "refreshTokenService", refreshTokenService);
        ReflectionTestUtils.setField(h, "authSupport", authSupport);
        ReflectionTestUtils.setField(h, "adminDosPasosPolicy", policy);
        return h;
    }

    @Test
    @DisplayName("nuevo-negocio: la política corta → 401 antes de crear nada, sin token ni refresh")
    void nuevoNegocioCorta() {
        ResponseEntity<?> r = nuevoNegocio(corta).nuevoNegocio(new RegistroEmpresaDTO(), request, response);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        verify(corta).cortarSiExige(admin, response, "nuevo-negocio");
        verifyNoInteractions(miembros, empresas, jwtUtil, refreshTokenService);
    }

    @Test
    @DisplayName("nuevo-negocio con el interruptor apagado: sigue igual (valida el formulario) y la política no consulta")
    void nuevoNegocioApagado() {
        ResponseEntity<?> r = nuevoNegocio(apagada).nuevoNegocio(new RegistroEmpresaDTO(), request, response);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        verify(miembros).countEmpresasByUsuarioId(5L);
        verifyNoInteractions(webAuthnDePolitica, refreshDePolitica);
    }

    // ── upgrade-emprendedor ─────────────────────────────────────────────────

    private final EmprendedorRegistroService emprendedorRegistroService = mock(EmprendedorRegistroService.class);

    private AuthRegistrationService registro(AdminDosPasosPolicy policy) {
        AuthRegistrationService s = new AuthRegistrationService();
        ReflectionTestUtils.setField(s, "authSupport", authSupport);
        ReflectionTestUtils.setField(s, "emprendedorRegistroService", emprendedorRegistroService);
        ReflectionTestUtils.setField(s, "adminDosPasosPolicy", policy);
        return s;
    }

    @Test
    @DisplayName("upgrade-emprendedor: la política corta → 401 antes de tocar la cuenta, sin sesión nueva")
    void upgradeCorta() {
        ResponseEntity<ResponseDTO> r = registro(corta).upgradeEmprendedor(new UpgradeEmprendedorDTO(), request, response);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        verify(corta).cortarSiExige(admin, response, "upgrade-emprendedor");
        verifyNoInteractions(emprendedorRegistroService);
        verify(authSupport, never()).buildAuthResponse(any());
    }

    @Test
    @DisplayName("upgrade-emprendedor con el interruptor apagado: sigue igual y la política no consulta")
    void upgradeApagado() {
        registro(apagada).upgradeEmprendedor(new UpgradeEmprendedorDTO(), request, response);

        verify(emprendedorRegistroService).upgradeExistingUser(any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
        verifyNoInteractions(webAuthnDePolitica, refreshDePolitica);
    }

    // ── vista de soporte (impersonación) ────────────────────────────────────

    private com.hotclick.service.ImpersonacionService soporte(AdminDosPasosPolicy policy,
                                                              com.hotclick.security.CompanyScope scope) {
        com.hotclick.service.ImpersonacionService s = new com.hotclick.service.ImpersonacionService();
        ReflectionTestUtils.setField(s, "empresaRepository", empresas);
        ReflectionTestUtils.setField(s, "miembroEmpresaRepository", miembros);
        ReflectionTestUtils.setField(s, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(s, "companyScope", scope);
        ReflectionTestUtils.setField(s, "adminDosPasosPolicy", policy);
        return s;
    }

    @Test
    @DisplayName("vista de soporte: la política corta → 403, sin token de soporte y sin leer la empresa")
    void soporteCorta() {
        var scope = mock(com.hotclick.security.CompanyScope.class);
        when(scope.getCurrentUser()).thenReturn(admin);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> soporte(corta, scope).iniciar(3L))
            .isInstanceOf(com.hotclick.exception.TenantAccessDeniedException.class);
        verify(corta).cortarSiExige(admin, null, "impersonacion");
        verifyNoInteractions(empresas, jwtUtil);
    }

    @Test
    @DisplayName("vista de soporte con el interruptor apagado: sigue igual (busca la empresa) y la política no consulta")
    void soporteApagado() {
        var scope = mock(com.hotclick.security.CompanyScope.class);
        when(scope.getCurrentUser()).thenReturn(admin);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> soporte(apagada, scope).iniciar(3L))
            .isInstanceOf(com.hotclick.exception.RecursoNoEncontradoException.class);
        verify(empresas).findById(3L);
        verifyNoInteractions(webAuthnDePolitica, refreshDePolitica);
    }

    private static Usuario admin() {
        Usuario u = new Usuario();
        u.setId(5L);
        u.setCorreo("admin@example.com");
        u.setEstado(Constants.ESTADO_ACTIVO);
        Rol rol = new Rol();
        rol.setNombreRol(Constants.ROL_ADMIN);
        u.setRoles(new java.util.ArrayList<>(List.of(rol)));
        return u;
    }
}
