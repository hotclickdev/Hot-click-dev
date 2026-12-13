package com.hotclick.service.auth;

import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.RolRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** H-112: Google sobre una cuenta existente. El administrador no se vincula; el dueño de negocio sí, con dos condiciones. Datos ficticios. */
@DisplayName("ClerkSync: vincular Google a una cuenta existente según su rol")
class ClerkSyncVinculoNegocioTest {

    private static final String CORREO = "dueno.ficticio@test.cr";
    private UsuarioRepository repo;
    private ClerkSyncService s;

    @BeforeEach
    void preparar() {
        repo = mock(UsuarioRepository.class);
        when(repo.findByClerkUserId(anyString())).thenReturn(Optional.empty());
        when(repo.findAllByCorreoIgnoreCase(anyString())).thenReturn(List.of());
        when(repo.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));
        s = new ClerkSyncService();
        ReflectionTestUtils.setField(s, "usuarioRepository", repo);
        ReflectionTestUtils.setField(s, "rolRepository", mock(RolRepository.class));
        ReflectionTestUtils.setField(s, "passwordEncoder", mock(PasswordEncoder.class));
        ReflectionTestUtils.setField(s, "authSupport", mock(AuthSupport.class));
    }

    private Usuario cuenta(boolean correoVerificado, boolean dosPasos, String... roles) {
        Usuario u = new Usuario();
        u.setId(10L);
        u.setCorreo(CORREO);
        u.setEstado(1);
        u.setCorreoVerificado(correoVerificado);
        u.setTwoFactorEnabled(dosPasos);
        List<Rol> lista = new ArrayList<>();
        for (String nombre : roles) {
            Rol r = new Rol();
            r.setNombreRol(nombre);
            lista.add(r);
        }
        u.setRoles(lista);
        when(repo.findByCorreo(CORREO)).thenReturn(Optional.of(u));
        return u;
    }

    @Test
    @DisplayName("Dueño de negocio con correo verificado y sin 2FA: se vincula")
    void negocioVerificadoSinDosPasos() {
        Usuario u = cuenta(true, false, Constants.ROL_EMPRENDEDOR);
        s.sync("user_dueno", CORREO, "Ana", "Ficticia", "", true);
        assertThat(u.getClerkUserId()).isEqualTo("user_dueno");
        verify(repo).save(u);
    }

    @Test
    @DisplayName("Dueño de negocio con el correo sin verificar: no se vincula")
    void negocioSinCorreoVerificado() {
        Usuario u = cuenta(false, false, Constants.ROL_EMPRENDEDOR);
        assertThatThrownBy(() -> s.sync("user_atacante", CORREO, "X", "", "", true)).isInstanceOf(SecurityException.class);
        assertThat(u.getClerkUserId()).isNull();
        verify(repo, never()).save(any(Usuario.class));
    }

    @Test
    @DisplayName("Dueño de negocio con verificación en dos pasos: no se vincula (Google se la saltaría)")
    void negocioConDosPasos() {
        Usuario u = cuenta(true, true, Constants.ROL_EMPRENDEDOR);
        assertThatThrownBy(() -> s.sync("user_dueno", CORREO, "Ana", "", "", true)).isInstanceOf(SecurityException.class);
        assertThat(u.getClerkUserId()).isNull();
        verify(repo, never()).save(any(Usuario.class));
    }

    @Test
    @DisplayName("Administrador: nunca se vincula, aunque tenga el correo verificado y sin 2FA")
    void administradorSiempreBloqueado() {
        Usuario u = cuenta(true, false, Constants.ROL_ADMIN);
        assertThatThrownBy(() -> s.sync("user_x", CORREO, "Ana", "", "", true)).isInstanceOf(SecurityException.class);
        assertThat(u.getClerkUserId()).isNull();
        verify(repo, never()).save(any(Usuario.class));
    }

    @Test
    @DisplayName("Administrador que además tiene rol de negocio: sigue bloqueado")
    void administradorYNegocioBloqueado() {
        Usuario u = cuenta(true, false, Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR);
        assertThatThrownBy(() -> s.sync("user_x", CORREO, "Ana", "", "", true)).isInstanceOf(SecurityException.class);
        assertThat(u.getClerkUserId()).isNull();
    }

    @Test
    @DisplayName("Comprador: se vincula como antes")
    void compradorSeVincula() {
        Usuario u = cuenta(true, false);
        s.sync("user_comprador", CORREO, "Ana", "Ficticia", "", true);
        assertThat(u.getClerkUserId()).isEqualTo("user_comprador");
    }

    @Test
    @DisplayName("Dueño ya vinculado a otro usuario de Clerk: conflicto, no se re-vincula")
    void yaVinculadoAOtro() {
        Usuario u = cuenta(true, false, Constants.ROL_EMPRENDEDOR);
        u.setClerkUserId("user_original");
        assertThatThrownBy(() -> s.sync("user_otro", CORREO, "X", "", "", true))
            .isInstanceOf(ClerkSyncService.ClerkVinculoConflictoException.class);
        assertThat(u.getClerkUserId()).isEqualTo("user_original");
    }
}
