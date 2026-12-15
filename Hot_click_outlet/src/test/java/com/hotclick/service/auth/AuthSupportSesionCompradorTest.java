package com.hotclick.service.auth;

import com.hotclick.dto.AuthResponse;
import com.hotclick.model.Empresa;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.PermisoRepository;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.UsuarioService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** google-cuenta-elevada: buildAuthResponseComprador con un JwtUtil real. Datos ficticios. */
@DisplayName("AuthSupport: sesión de comprador para cuenta elevada")
class AuthSupportSesionCompradorTest {

    private static final String SECRETO = "secreto-de-prueba-ficticio-de-mas-de-32-caracteres";

    private final JwtUtil jwtUtil = new JwtUtil();
    private final RefreshTokenService refresh = mock(RefreshTokenService.class);
    private final PermisoRepository permisos = mock(PermisoRepository.class);
    private final AuthSupport authSupport = new AuthSupport();

    AuthSupportSesionCompradorTest() {
        ReflectionTestUtils.setField(jwtUtil, "secretKey", SECRETO);
        ReflectionTestUtils.setField(authSupport, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(authSupport, "refreshTokenService", refresh);
        ReflectionTestUtils.setField(authSupport, "permisoRepository", permisos);
        ReflectionTestUtils.setField(authSupport, "usuarioService", mock(UsuarioService.class));
    }

    private Usuario admin(int estado) {
        Usuario u = new Usuario();
        u.setId(7L);
        u.setCorreo("admin.ficticio@test.cr");
        u.setNombre("Admin");
        u.setEstado(estado);
        u.setCorreoVerificado(true);
        Rol rol = new Rol();
        rol.setNombreRol("ADMIN");
        u.setRoles(List.of(rol));
        Empresa e = new Empresa();
        e.setId(3L);
        e.setSlug("negocio-ficticio");
        u.setEmpresa(e);
        return u;
    }

    @Test
    @DisplayName("JWT USUARIO_FINAL marcado, sin negocio ni permisos; sin refresh y se cierra el de este navegador")
    void sesionCompradorSinPrivilegios() {
        Usuario u = admin(1);
        AuthResponse r = authSupport.buildAuthResponseComprador(u, "ADMIN");

        assertThat(r.getRol()).isEqualTo("USUARIO_FINAL");
        assertThat(r.getCuentaElevada()).isEqualTo("ADMIN");
        assertThat(r.getRefreshToken()).isNull();
        assertThat(r.getEmpresaId()).isNull();
        assertThat(r.getEmpresaSlug()).isNull();
        assertThat(r.getPermisos()).isEmpty();
        assertThat(r.getRolEquipo()).isNull();
        assertThat(r.getCapacidades()).isNull();
        String jwt = r.getAccessToken();
        assertThat(jwtUtil.isSesionCompradorToken(jwt)).isTrue();
        assertThat(jwtUtil.extractRol(jwt)).isEqualTo("USUARIO_FINAL");
        assertThat(jwtUtil.extractEmpresaId(jwt)).isNull();
        assertThat(jwtUtil.extractPermisos(jwt)).isEmpty();
        assertThat(jwtUtil.extractUserId(jwt)).isEqualTo(7L);
        verify(refresh).cerrarSesionDeEsteNavegador(u);
        verify(refresh, never()).crear(any(Usuario.class));
        verify(refresh, never()).crear(any(Usuario.class), any());
        verifyNoInteractions(permisos);
    }

    @Test
    @DisplayName("Cuenta no activa: sin tokens, igual que el login normal")
    void cuentaNoActivaSinTokens() {
        assertThatThrownBy(() -> authSupport.buildAuthResponseComprador(admin(2), "ADMIN"))
            .isInstanceOf(CuentaNoActivaException.class);
        verifyNoInteractions(refresh);
    }

    @Test
    @DisplayName("Un token normal no lleva la marca de comprador")
    void tokenNormalSinMarca() {
        String normal = jwtUtil.generateTokenFull("x@test.cr", 1L, "ADMIN", null, null, List.of());
        assertThat(jwtUtil.isSesionCompradorToken(normal)).isFalse();
        assertThat(jwtUtil.isSesionCompradorToken("no-es-un-jwt")).isFalse();
    }
}
