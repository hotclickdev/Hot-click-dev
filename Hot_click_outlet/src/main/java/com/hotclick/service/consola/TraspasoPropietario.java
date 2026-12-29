package com.hotclick.service.consola;

import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CapacidadesEquipo;
import com.hotclick.security.PlatformStaff;
import com.hotclick.utils.Constants;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Deja a una persona como único PROPIETARIO de un negocio; quien lo era pasa a ADMIN de equipo. Lo usan la consola
 * (miembro existente) y la aceptación de una invitación de dueño. El llamador ya bloqueó el negocio
 * ({@code findByIdForUpdate}) y ya dejó la auditoría en esta misma transacción.
 */
@Service
public class TraspasoPropietario {

    private final MiembroEmpresaRepository miembros;
    private final UsuarioRepository usuarios;

    public TraspasoPropietario(MiembroEmpresaRepository miembros, UsuarioRepository usuarios) {
        this.miembros = miembros;
        this.usuarios = usuarios;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void dejarComoUnicoDueno(Usuario nuevo, Empresa empresa) {
        if (esCuentaPlataforma(nuevo)) {
            throw new IllegalArgumentException("Una cuenta de la plataforma no puede ser dueña de un negocio");
        }
        MiembroEmpresa fila = miembros.findByUsuarioIdAndEmpresaId(nuevo.getId(), empresa.getId())
            .orElseGet(() -> new MiembroEmpresa(nuevo, empresa, CapacidadesEquipo.PROPIETARIO));
        if (!Integer.valueOf(1).equals(fila.getEstado())) {
            fila.setEstado(1);
            fila.setFechaIngreso(LocalDateTime.now(Constants.ZONA_CR));
        }
        fila.setRolEnEmpresa(CapacidadesEquipo.PROPIETARIO);
        miembros.save(fila);

        List<MiembroEmpresa> anteriores = miembros.findByEmpresaIdAndEstado(empresa.getId(), 1).stream()
            .filter(m -> CapacidadesEquipo.PROPIETARIO.equals(m.getRolEnEmpresa()))
            .filter(m -> !nuevo.getId().equals(m.getUsuario().getId()))
            .toList();
        anteriores.forEach(m -> m.setRolEnEmpresa(CapacidadesEquipo.ADMIN));
        miembros.saveAll(anteriores);

        // Dueños antiguos: sin fila en miembro_empresa, PropietarioGuard los toma como dueños por usuario.empresa.
        miembros.saveAll(duenosSinFila(empresa.getId()).stream()
            .filter(u -> !nuevo.getId().equals(u.getId()))
            .map(u -> new MiembroEmpresa(u, empresa, CapacidadesEquipo.ADMIN))
            .toList());
    }

    /** Vendedores con {@code usuario.empresa} en este negocio y sin ninguna fila de equipo (activa o no). */
    public List<Usuario> duenosSinFila(Long empresaId) {
        return usuarios.findByEmpresaIdConRoles(empresaId).stream()
            .filter(u -> tieneRol(u, Constants.ROL_EMPRENDEDOR) && !esCuentaPlataforma(u))
            .filter(u -> miembros.findByUsuarioIdAndEmpresaId(u.getId(), empresaId).isEmpty())
            .toList();
    }

    public static boolean esCuentaPlataforma(Usuario u) {
        return u.getRoles().stream()
            .anyMatch(r -> Constants.ROL_ADMIN.equals(r.getNombreRol()) || PlatformStaff.esStaff(r.getNombreRol()));
    }

    static boolean tieneRol(Usuario u, String rol) {
        return u.getRoles().stream().anyMatch(r -> rol.equals(r.getNombreRol()));
    }
}
