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

/**
 * H-112 y google-cuenta-elevada: Google sobre una cuenta existente. Google da identidad, nunca privilegios: ADMIN y
 * dueño sin correo verificado o con 2FA entran como comprador; dueño verificado y sin 2FA, con su rol. Datos ficticios.
 */
@DisplayName("ClerkSync: vincular Google a una cuenta existente según su rol")
class ClerkSyncVinculoNegocioTest {

    private static final String CORREO = "dueno.ficticio@test.cr";
    private UsuarioRepository repo;
    private ClerkSyncService s;
    private AuthSupport authSupport;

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
        authSupport = mock(AuthSupport.class);
        ReflectionTestUtils.setField(s, "authSupport", authSupport);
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
        verify(authSupport).buildAuthResponse(u);
        verify(authSupport, never()).buildAuthResponseComprador(any(Usuario.class), anyString());
    }

    @Test
    @DisplayName("Dueño de negocio con el correo sin verificar: se vincula pero entra solo como comprador")
    void negocioSinCorreoVerificado() {
        Usuario u = cuenta(false, false, Constants.ROL_EMPRENDEDOR);
        s.sync("user_dueno", CORREO, "X", "", "", true);
        assertThat(u.getClerkUserId()).isEqualTo("user_dueno");
        verify(authSupport).buildAuthResponseComprador(u, ClerkSyncService.ELEVADA_NEGOCIO);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("Dueño de negocio con verificación en dos pasos: entra solo como comprador (Google se la saltaría)")
    void negocioConDosPasos() {
        Usuario u = cuenta(true, true, Constants.ROL_EMPRENDEDOR);
        s.sync("user_dueno", CORREO, "Ana", "", "", true);
        verify(authSupport).buildAuthResponseComprador(u, ClerkSyncService.ELEVADA_NEGOCIO);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("Dueño con 2FA ya vinculado a Google: sigue entrando solo como comprador")
    void negocioConDosPasosYaVinculado() {
        Usuario u = cuenta(true, true, Constants.ROL_EMPRENDEDOR);
        u.setClerkUserId("user_dueno");
        when(repo.findByClerkUserId("user_dueno")).thenReturn(Optional.of(u));
        s.sync("user_dueno", CORREO, "Ana", "", "", true);
        verify(authSupport).buildAuthResponseComprador(u, ClerkSyncService.ELEVADA_NEGOCIO);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("Administrador: entra solo como comprador, aunque tenga el correo verificado y sin 2FA")
    void administradorSoloComprador() {
        Usuario u = cuenta(true, false, Constants.ROL_ADMIN);
        s.sync("user_x", CORREO, "Ana", "", "", true);
        assertThat(u.getClerkUserId()).isEqualTo("user_x");
        verify(authSupport).buildAuthResponseComprador(u, ClerkSyncService.ELEVADA_ADMIN);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("Administrador ya vinculado a Google: sigue entrando solo como comprador")
    void administradorYaVinculado() {
        Usuario u = cuenta(true, false, Constants.ROL_ADMIN);
        u.setClerkUserId("user_x");
        when(repo.findByClerkUserId("user_x")).thenReturn(Optional.of(u));
        s.sync("user_x", CORREO, "Ana", "", "", true);
        verify(authSupport).buildAuthResponseComprador(u, ClerkSyncService.ELEVADA_ADMIN);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("Administrador que además tiene rol de negocio: cuenta como ADMIN, solo comprador")
    void administradorYNegocioSoloComprador() {
        Usuario u = cuenta(true, false, Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR);
        s.sync("user_x", CORREO, "Ana", "", "", true);
        verify(authSupport).buildAuthResponseComprador(u, ClerkSyncService.ELEVADA_ADMIN);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("Administrador ya vinculado a otro usuario de Clerk: conflicto, sin sesión")
    void administradorYaVinculadoAOtro() {
        Usuario u = cuenta(true, false, Constants.ROL_ADMIN);
        u.setClerkUserId("user_original");
        assertThatThrownBy(() -> s.sync("user_otro", CORREO, "X", "", "", true))
            .isInstanceOf(ClerkSyncService.ClerkVinculoConflictoException.class);
        assertThat(u.getClerkUserId()).isEqualTo("user_original");
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
        verify(authSupport, never()).buildAuthResponseComprador(any(Usuario.class), anyString());
    }

    @Test
    @DisplayName("Comprador: se vincula como antes, con su sesión normal")
    void compradorSeVincula() {
        Usuario u = cuenta(true, false);
        s.sync("user_comprador", CORREO, "Ana", "Ficticia", "", true);
        assertThat(u.getClerkUserId()).isEqualTo("user_comprador");
        verify(authSupport).buildAuthResponse(u);
        verify(authSupport, never()).buildAuthResponseComprador(any(Usuario.class), anyString());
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
