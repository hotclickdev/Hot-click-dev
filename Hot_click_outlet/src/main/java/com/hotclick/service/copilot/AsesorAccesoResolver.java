package com.hotclick.service.copilot;

import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.security.CapacidadesEquipo;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
import com.hotclick.service.auth.RolMembresia;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Rol de equipo y capacidades del usuario autenticado en el negocio de la sesión. Falla cerrado: sin usuario,
 * sin membresía activa, con rol desconocido o en una sesión de soporte («ver como el negocio», que no debe gastar
 * el cupo del cliente) no hay acceso. El ADMIN de plataforma tampoco entra (no es miembro del negocio).
 */
@Component
public class AsesorAccesoResolver {

    private final CompanyScope companyScope;
    private final PropietarioGuard propietarioGuard;
    private final MiembroEmpresaRepository miembros;

    public AsesorAccesoResolver(CompanyScope companyScope, PropietarioGuard propietarioGuard,
                                MiembroEmpresaRepository miembros) {
        this.companyScope = companyScope;
        this.propietarioGuard = propietarioGuard;
        this.miembros = miembros;
    }

    public Optional<AsesorAcceso> resolver(Long empresaId) {
        if (empresaId == null || companyScope.isImpersonating()) return Optional.empty();
        // El ADMIN de plataforma no entra: no es miembro del negocio y no debe gastar su cupo ni escribir en su historial.
        if (companyScope.isAdminIT()) return Optional.empty();
        Usuario usuario = companyScope.getCurrentUser();
        if (usuario == null) return Optional.empty();
        String rol;
        if (propietarioGuard.esPropietario(usuario, empresaId)) {
            rol = CapacidadesEquipo.PROPIETARIO;
        } else {
            rol = miembros.findByUsuarioIdAndEmpresaId(usuario.getId(), empresaId)
                .filter(m -> Integer.valueOf(1).equals(m.getEstado()))
                .map((MiembroEmpresa m) -> RolMembresia.rolEquipo(m))
                .orElse(null);
        }
        if (rol == null) return Optional.empty();
        Set<String> capacidades = new HashSet<>(CapacidadesEquipo.de(rol));
        if (capacidades.isEmpty()) return Optional.empty();
        return Optional.of(new AsesorAcceso(empresaId, usuario.getId(), rol, Set.copyOf(capacidades)));
    }
}
