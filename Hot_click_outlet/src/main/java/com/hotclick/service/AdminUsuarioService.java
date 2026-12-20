package com.hotclick.service;

import com.hotclick.exception.AdminProtegidoException;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.RolRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.utils.Constants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AdminUsuarioService {

    private static final List<String> ROLES_APROBACION = List.of(
        Constants.ROL_USUARIO_FINAL, Constants.ROL_ADMIN, Constants.ROL_EMPRENDEDOR);

    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private RolRepository rolRepository;
    @Autowired private com.hotclick.security.LiberadorFallos liberadorFallos;
    @Autowired private SesionesUsuarioService sesionesUsuarioService;

    @Transactional(readOnly = true)
    public List<Usuario> listarTodos() {
        return usuarioRepository.findAllWithRolesOrderByIdDesc();
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listarOperadores() {
        return usuarioRepository.findOperadores().stream().map(this::filaOperador).toList();
    }

    @Transactional(readOnly = true)
    public List<Usuario> listarPendientes() {
        return usuarioRepository.findByEstadoOrderByIdDesc(Constants.ESTADO_PENDIENTE);
    }

    @Transactional
    public String aprobar(Long id, String rolNombre) {
        String rol = rolNombre == null ? Constants.ROL_USUARIO_FINAL : rolNombre.trim();
        if (!ROLES_APROBACION.contains(rol)) {
            throw new IllegalArgumentException("Rol inválido: " + rol);
        }
        Rol entidadRol = rolRepository.findByNombreRol(rol)
            .orElseThrow(() -> new IllegalStateException("Rol '" + rol + "' no existe en la BD"));
        Usuario usuario = usuarioConRoles(id);
        usuario.setEstado(Constants.ESTADO_ACTIVO);
        usuario.getRoles().clear();
        usuario.getRoles().add(entidadRol);
        usuarioRepository.save(usuario);
        return rol;
    }

    @Transactional
    public void cambiarRol(Long id, String rolNombre) {
        if (rolNombre == null || rolNombre.isBlank()) {
            throw new IllegalArgumentException("El campo 'rol' es requerido");
        }
        Rol rol = rolRepository.findByNombreRol(rolNombre.trim())
            .orElseThrow(() -> new IllegalArgumentException("Rol '" + rolNombre + "' no existe"));
        if (!Constants.ROL_ADMIN.equals(rol.getNombreRol())) {
            protegerAdmin(id);
        }
        Usuario usuario = usuarioConRoles(id);
        usuario.getRoles().clear();
        usuario.getRoles().add(rol);
        usuarioRepository.save(usuario);
    }

    public void rechazar(Long id) {
        setEstado(id, Constants.ESTADO_ELIMINADO);
    }

    public void eliminar(Long id) {
        setEstado(id, Constants.ESTADO_ELIMINADO);
    }

    public String cambiarEstado(Long id, int nuevoEstado) {
        if (nuevoEstado != Constants.ESTADO_ACTIVO && nuevoEstado != Constants.ESTADO_INACTIVO) {
            throw new IllegalArgumentException("Estado inválido (usa 1=activo, 2=inactivo)");
        }
        setEstado(id, nuevoEstado);
        return nuevoEstado == Constants.ESTADO_ACTIVO ? "Usuario activado" : "Usuario desactivado";
    }

    public void restaurar(Long id) {
        Usuario usuario = usuario(id);
        if (usuario.getEstado() == null || usuario.getEstado() != Constants.ESTADO_ELIMINADO) {
            throw new IllegalArgumentException("El usuario no está eliminado");
        }
        usuario.setEstado(Constants.ESTADO_ACTIVO);
        usuario.setMotivoEliminacion(null);
        usuarioRepository.save(usuario);
    }

    public void bloquear(Long id) {
        protegerAdmin(id);
        Usuario usuario = usuario(id);
        if (usuario.getEstado() != null && usuario.getEstado() == Constants.ESTADO_ELIMINADO) {
            throw new IllegalArgumentException("No se puede bloquear un usuario eliminado");
        }
        usuario.setEstado(Constants.ESTADO_SUSPENDIDO);
        usuarioRepository.save(usuario);
        sesionesUsuarioService.cortarSesiones(usuario);
    }

    public void desbloquear(Long id) {
        Usuario usuario = usuario(id);
        if (usuario.getEstado() == null || usuario.getEstado() != Constants.ESTADO_SUSPENDIDO) {
            throw new IllegalArgumentException("El usuario no está bloqueado");
        }
        usuario.setEstado(Constants.ESTADO_ACTIVO);
        usuario.setBloqueadoHasta(null);
        usuarioRepository.save(usuario);
        // Los contadores de fallos (global y por IP) se limpian junto con bloqueadoHasta: si no, el primer error
        // después del desbloqueo volvía a bloquear la cuenta.
        liberadorFallos.liberar(usuario.getId()); // tras el commit y en transacción aparte
    }

    /**
     * F3a-004: si el objetivo es un ADMIN activo, rechaza la acción cuando es la propia cuenta de quien la pide
     * o cuando es el último admin activo (409). Sobre usuarios que no son admin no hace nada.
     */
    private void protegerAdmin(Long id) {
        if (usuarioRepository.countAdminActivoPorId(id) == 0) {
            return;
        }
        if (esCuentaPropia(id)) {
            throw new AdminProtegidoException(AdminProtegidoException.MENSAJE_PROPIA_CUENTA);
        }
        if (usuarioRepository.countAdminsActivos() <= 1) {
            throw new AdminProtegidoException(AdminProtegidoException.MENSAJE_ULTIMO_ADMIN);
        }
    }

    private boolean esCuentaPropia(Long id) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null) {
            return false;
        }
        return usuarioRepository.findByCorreo(auth.getName()).map(u -> id.equals(u.getId())).orElse(false);
    }

    private Usuario usuario(Long id) {
        return usuarioRepository.findById(id)
            .orElseThrow(() -> new RecursoNoEncontradoException("Usuario no encontrado"));
    }

    private Usuario usuarioConRoles(Long id) {
        return usuarioRepository.findByIdWithRoles(id)
            .orElseThrow(() -> new RecursoNoEncontradoException("Usuario no encontrado"));
    }

    private void setEstado(Long id, int estado) {
        if (estado != Constants.ESTADO_ACTIVO) {
            protegerAdmin(id);
        }
        Usuario usuario = usuario(id);
        usuario.setEstado(estado);
        // Motivo: ELIMINADO desde aquí es siempre decisión de admin (no reinvitable); al volver a ACTIVO se limpia.
        if (estado == Constants.ESTADO_ELIMINADO) {
            usuario.setMotivoEliminacion(Constants.MOTIVO_ELIMINACION_ADMIN);
        } else if (estado == Constants.ESTADO_ACTIVO) {
            usuario.setMotivoEliminacion(null);
        }
        usuarioRepository.save(usuario);
        // Cualquier estado distinto de activo (eliminado, rechazado, inactivo) corta las sesiones vivas.
        if (estado != Constants.ESTADO_ACTIVO) {
            sesionesUsuarioService.cortarSesiones(usuario);
        }
    }

    private Map<String, Object> filaOperador(Usuario usuario) {
        Map<String, Object> fila = new LinkedHashMap<>();
        fila.put("id", usuario.getId());
        fila.put("nombre", nombreVisible(usuario));
        fila.put("correo", usuario.getCorreo());
        fila.put("rol", Constants.ROL_ADMIN);
        return fila;
    }

    private String nombreVisible(Usuario usuario) {
        String nombre = usuario.getNombre() == null ? "" : usuario.getNombre().trim();
        String apellido = usuario.getApellidoPaterno() == null ? "" : usuario.getApellidoPaterno().trim();
        String junto = (nombre + " " + apellido).trim();
        return junto.isEmpty() ? "Operador" : junto;
    }
}
