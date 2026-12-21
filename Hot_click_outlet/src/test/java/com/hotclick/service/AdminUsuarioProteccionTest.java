package com.hotclick.service;

import com.hotclick.exception.AdminProtegidoException;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.RolRepository;
import com.hotclick.repository.UsuarioRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** F3a-004: un admin no se bloquea/elimina/degrada a sí mismo ni deja la plataforma sin admin activo. */
@ExtendWith(MockitoExtension.class)
class AdminUsuarioProteccionTest {

    @Mock private UsuarioRepository usuarioRepository;
    @Mock private RolRepository rolRepository;
    @Mock private SesionesUsuarioService sesionesUsuarioService;
    @Mock private AuditoriaAdminRegistroService auditoria;
    @InjectMocks private AdminUsuarioService service;

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void adminNoPuedeBloquearseASiMismo() {
        actuarComo("yo@hotclick.test", 7L);
        when(usuarioRepository.countAdminActivoPorId(7L)).thenReturn(1L);

        assertThatThrownBy(() -> service.bloquear(7L))
            .isInstanceOf(AdminProtegidoException.class)
            .hasMessageContaining("propia cuenta");
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void adminNoPuedeEliminarseNiDesactivarse() {
        actuarComo("yo@hotclick.test", 7L);
        when(usuarioRepository.countAdminActivoPorId(7L)).thenReturn(1L);

        assertThatThrownBy(() -> service.eliminar(7L)).isInstanceOf(AdminProtegidoException.class);
        assertThatThrownBy(() -> service.cambiarEstado(7L, 2)).isInstanceOf(AdminProtegidoException.class);
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void adminNoPuedeDegradarseASiMismo() {
        actuarComo("yo@hotclick.test", 7L);
        Rol comprador = new Rol();
        comprador.setNombreRol("USUARIO_FINAL");
        when(rolRepository.findByNombreRol("USUARIO_FINAL")).thenReturn(Optional.of(comprador));
        when(usuarioRepository.countAdminActivoPorId(7L)).thenReturn(1L);

        assertThatThrownBy(() -> service.cambiarRol(7L, "USUARIO_FINAL")).isInstanceOf(AdminProtegidoException.class);
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void noSePuedeBloquearAlUltimoAdminActivo() {
        actuarComo("otro@hotclick.test", 9L);
        when(usuarioRepository.countAdminActivoPorId(7L)).thenReturn(1L);
        when(usuarioRepository.countAdminsActivos()).thenReturn(1L);

        assertThatThrownBy(() -> service.bloquear(7L))
            .isInstanceOf(AdminProtegidoException.class)
            .hasMessageContaining("al menos un administrador activo");
    }

    @Test
    void otroAdminSiPuedeBloquearConOtroAdminActivo() {
        actuarComo("otro@hotclick.test", 9L);
        Usuario objetivo = new Usuario();
        objetivo.setId(7L);
        when(usuarioRepository.countAdminActivoPorId(7L)).thenReturn(1L);
        when(usuarioRepository.countAdminsActivos()).thenReturn(2L);
        when(usuarioRepository.findById(7L)).thenReturn(Optional.of(objetivo));

        service.bloquear(7L);

        verify(usuarioRepository).save(objetivo);
    }

    private void actuarComo(String correo, Long id) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(correo, "x", "ROLE_ADMIN"));
        Usuario u = new Usuario();
        u.setId(id);
        when(usuarioRepository.findByCorreo(correo)).thenReturn(Optional.of(u));
    }
}
