package com.hotclick.security;

import com.hotclick.model.Usuario;
import com.hotclick.repository.MiembroEmpresaRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * P9-04 / P10-02: acciones irreversibles o de dinero del negocio (borrar datos, pedir retiros)
 * solo para el PROPIETARIO. Los miembros de equipo (EDITOR, LECTOR, …) llevan rol Spring
 * EMPRENDEDOR, así que el rol solo no alcanza. Sesión de soporte (impersonación) tampoco.
 */
@Component
public class PropietarioGuard {

    public static final String MSG = "Solo el propietario del negocio puede hacer esto.";

    private final CompanyScope companyScope;
    private final MiembroEmpresaRepository miembros;

    public PropietarioGuard(CompanyScope companyScope, MiembroEmpresaRepository miembros) {
        this.companyScope = companyScope;
        this.miembros = miembros;
    }

    public boolean esPropietario(Usuario u, Long empresaId) {
        if (u == null || empresaId == null) return false;
        var fila = miembros.findByUsuarioIdAndEmpresaId(u.getId(), empresaId);
        if (fila.isPresent()) {
            return Integer.valueOf(1).equals(fila.get().getEstado())
                && CapacidadesEquipo.PROPIETARIO.equals(fila.get().getRolEnEmpresa());
        }
        // Dueños antiguos sin fila en miembro_empresa: el negocio está en su usuario.
        return empresaId.equals(u.getEmpresaId());
    }

    /**
     * QA3-012/017/019: guarda única de rol de empresa para acciones de gestión del negocio
     * (equipo, plan, visibilidad, datos fiscales y .p12). Pasa el PROPIETARIO de la empresa
     * (sin sesión de soporte) o el ADMIN de plataforma; EDITOR/LECTOR/ADMIN de equipo, no.
     */
    public boolean puedeGestionarEmpresa(Long empresaId) {
        if (companyScope.isAdminIT()) return true;
        return !companyScope.isImpersonating() && esPropietario(companyScope.getCurrentUser(), empresaId);
    }

    /**
     * Sesión de soporte («Ver como el negocio») en MODO ESCRITURA sobre ESE negocio: la emite solo un ADMIN de
     * plataforma, con motivo, y JwtRequestFilter audita cada escritura. Otro negocio o solo lectura: false.
     */
    public boolean esSoporteConEscritura(Long empresaId) {
        return empresaId != null && companyScope.isImpersonationWriteMode()
            && empresaId.equals(companyScope.getCurrentEmpresaId());
    }

    /**
     * Cambios del panel que no son dinero (perfil, apariencia, equipo, sucursales, borrar un pedido): el PROPIETARIO,
     * el ADMIN de plataforma o soporte con escritura. Retiros, datos de cobro, plan y datos fiscales NO usan esta
     * regla: siguen con {@link #puedeGestionarEmpresa} o {@link #exigirPropietario}, que niegan a soporte.
     */
    public boolean puedeEditarNegocio(Long empresaId) {
        return puedeGestionarEmpresa(empresaId) || esSoporteConEscritura(empresaId);
    }

    /**
     * N-029: lecturas de datos solo-dueño (situación fiscal, factura a HotClick, comisión). Pasa el PROPIETARIO, el
     * ADMIN de plataforma y la sesión de soporte "ver como el negocio" (la emite solo un ADMIN); EDITOR, LECTOR,
     * CAJERO y ADMIN de equipo, no. Solo lectura: las escrituras siguen con {@link #puedeGestionarEmpresa}.
     */
    public boolean puedeLeerDatosDueno(Long empresaId) {
        return companyScope.isImpersonating() || puedeGestionarEmpresa(empresaId);
    }

    /**
     * Visibilidad pública de la tienda: además del PROPIETARIO y del ADMIN de plataforma, la puede cambiar el
     * ADMIN de equipo activo y soporte con escritura. EDITOR, LECTOR y CAJERO, no.
     */
    public boolean puedeCambiarVisibilidad(Long empresaId) {
        return puedeEditarNegocio(empresaId) || esAdminEquipo(empresaId);
    }

    /**
     * Rol CAJERO asignable. Miembro nuevo ({@code usuarioObjetivoId == null}, invitación): PROPIETARIO (o ADMIN de
     * plataforma) o ADMIN de equipo activo sin sesión de soporte. Miembro existente (cambio de rol): solo el
     * PROPIETARIO o soporte con escritura, y nunca sobre sí mismo; el ADMIN de equipo no se asigna CAJERO ni convierte a EDITOR/LECTOR.
     */
    public boolean puedeAsignarCajero(Long empresaId, Long usuarioObjetivoId) {
        if (usuarioObjetivoId == null) return puedeGestionarEmpresa(empresaId) || esAdminEquipo(empresaId);
        Usuario u = companyScope.getCurrentUser();
        if (u != null && usuarioObjetivoId.equals(u.getId())) return false;
        return puedeEditarNegocio(empresaId);
    }

    /** ADMIN de equipo activo en esa empresa, sin sesión de soporte (no es el ADMIN de plataforma). */
    public boolean esAdminEquipo(Long empresaId) {
        if (empresaId == null || companyScope.isImpersonating()) return false;
        Usuario u = companyScope.getCurrentUser();
        if (u == null) return false;
        return miembros.findByUsuarioIdAndEmpresaId(u.getId(), empresaId)
            .map(f -> Integer.valueOf(1).equals(f.getEstado()) && CapacidadesEquipo.ADMIN.equals(f.getRolEnEmpresa()))
            .orElse(false);
    }

    /** Miembro activo con rol LECTOR en esa empresa (no aplica a ADMIN de plataforma). */
    public boolean esLector(Long empresaId) {
        return tieneRolEquipo(empresaId, CapacidadesEquipo.LECTOR);
    }

    /** Miembro activo con rol CAJERO en esa empresa (solo opera el POS; no aplica a ADMIN de plataforma). */
    public boolean esCajero(Long empresaId) {
        return tieneRolEquipo(empresaId, CapacidadesEquipo.CAJERO);
    }

    private boolean tieneRolEquipo(Long empresaId, String rol) {
        if (empresaId == null || companyScope.isAdminIT()) return false;
        Usuario u = companyScope.getCurrentUser();
        if (u == null) return false;
        return miembros.findByUsuarioIdAndEmpresaId(u.getId(), empresaId)
            .map(f -> Integer.valueOf(1).equals(f.getEstado()) && rol.equals(f.getRolEnEmpresa()))
            .orElse(false);
    }

    /**
     * QA2/QA1 área 2: lecturas de billing, wallet, cobros y facturas. Misma regla que
     * {@link #puedeGestionarEmpresa}: PROPIETARIO (sin impersonación) o ADMIN de plataforma; si no, 403.
     */
    public void exigirGestionEmpresa(Long empresaId) {
        if (!puedeGestionarEmpresa(empresaId)) throw new AccessDeniedException(MSG);
    }

    /** PROPIETARIO de la empresa con su propia sesión (sin soporte); el ADMIN de plataforma no cuenta. */
    public boolean esPropietarioSinSoporte(Long empresaId) {
        return !companyScope.isImpersonating() && esPropietario(companyScope.getCurrentUser(), empresaId);
    }

    /** Lanza 403 si el usuario actual no es propietario de la empresa del token. */
    public void exigirPropietario(Long empresaId) {
        if (companyScope.isImpersonating() || !esPropietario(companyScope.getCurrentUser(), empresaId)) {
            throw new AccessDeniedException(MSG);
        }
    }
}
