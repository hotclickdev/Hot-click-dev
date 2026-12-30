package com.hotclick.service;

import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.RolRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** F3a-003: cada acción de admin sobre usuarios deja una fila de auditoría, solo con ids y estados. */
@ExtendWith(MockitoExtension.class)
class AdminUsuarioAuditoriaTest {

    @Mock private UsuarioRepository usuarioRepository;
    @Mock private RolRepository rolRepository;
    @Mock private SesionesUsuarioService sesionesUsuarioService;
    @Mock private com.hotclick.security.LiberadorFallos liberadorFallos;
    @Mock private AuditoriaAdminRegistroService auditoria;
    @InjectMocks private AdminUsuarioService service;

    private Usuario usuario(int estado) {
        Usuario u = new Usuario();
        u.setId(5L);
        u.setCorreo("secreto@ejemplo.test");
        u.setEstado(estado);
        u.setRoles(new java.util.ArrayList<>());
        return u;
    }

    private String detalle(String accion) {
        ArgumentCaptor<String> d = ArgumentCaptor.forClass(String.class);
        verify(auditoria).registrarAccionAdmin(eq(accion), eq("USUARIO"), eq(5L), isNull(), d.capture());
        assertThat(d.getValue()).doesNotContain("secreto@ejemplo.test");
        return d.getValue();
    }

    @Test
    void bloquearAudita() {
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(usuario(Constants.ESTADO_ACTIVO)));
        service.bloquear(5L);
        assertThat(detalle("USUARIO_BLOQUEADO")).contains("→" + Constants.ESTADO_SUSPENDIDO);
    }

    @Test
    void desbloquearAudita() {
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(usuario(Constants.ESTADO_SUSPENDIDO)));
        service.desbloquear(5L);
        detalle("USUARIO_DESBLOQUEADO");
    }

    @Test
    void eliminarAudita() {
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(usuario(Constants.ESTADO_ACTIVO)));
        service.eliminar(5L);
        assertThat(detalle("USUARIO_ELIMINADO")).isEqualTo("estado " + Constants.ESTADO_ACTIVO + "→" + Constants.ESTADO_ELIMINADO);
    }

    @Test
    void rechazarAudita() {
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(usuario(Constants.ESTADO_PENDIENTE)));
        service.rechazar(5L);
        detalle("USUARIO_RECHAZADO");
    }

    @Test
    void cambiarEstadoAudita() {
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(usuario(Constants.ESTADO_ACTIVO)));
        service.cambiarEstado(5L, Constants.ESTADO_INACTIVO);
        assertThat(detalle("USUARIO_ESTADO")).contains("→" + Constants.ESTADO_INACTIVO);
    }

    @Test
    void restaurarAudita() {
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(usuario(Constants.ESTADO_ELIMINADO)));
        service.restaurar(5L);
        detalle("USUARIO_RESTAURADO");
    }

    @Test
    void cambiarRolAuditaAntesYDespues() {
        Rol antes = new Rol();
        antes.setNombreRol(Constants.ROL_USUARIO_FINAL);
        Rol nuevo = new Rol();
        nuevo.setNombreRol(Constants.ROL_EMPRENDEDOR);
        Usuario u = usuario(Constants.ESTADO_ACTIVO);
        u.getRoles().add(antes);
        when(rolRepository.findByNombreRol(Constants.ROL_EMPRENDEDOR)).thenReturn(Optional.of(nuevo));
        when(usuarioRepository.findByIdWithRoles(5L)).thenReturn(Optional.of(u));
        service.cambiarRol(5L, Constants.ROL_EMPRENDEDOR);
        assertThat(detalle("USUARIO_ROL")).isEqualTo("rol " + Constants.ROL_USUARIO_FINAL + "→" + Constants.ROL_EMPRENDEDOR);
    }

    @Test
    void aprobarAudita() {
        Rol r = new Rol();
        r.setNombreRol(Constants.ROL_USUARIO_FINAL);
        when(rolRepository.findByNombreRol(Constants.ROL_USUARIO_FINAL)).thenReturn(Optional.of(r));
        when(usuarioRepository.findByIdWithRoles(5L)).thenReturn(Optional.of(usuario(Constants.ESTADO_PENDIENTE)));
        service.aprobar(5L, null);
        detalle("USUARIO_APROBADO");
    }
}
