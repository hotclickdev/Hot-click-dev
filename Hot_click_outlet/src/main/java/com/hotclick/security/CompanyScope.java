package com.hotclick.security;

import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.model.Usuario;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.UsuarioRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Punto central de control de aislamiento por empresa (tenant).
 *
 * Uso típico en un controller:
 *   Long empresaId = companyScope.getCurrentEmpresaId();   // null si ADMIN
 *   companyScope.assertCanAccess(recurso.getEmpresa().getId());  // 403 si no es su empresa
 */
@Component
public class CompanyScope {

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private MiembroEmpresaRepository miembroEmpresaRepository;

    /**
     * Retorna el empresa_id del usuario autenticado.
     * Lee primero del JWT (claim empresaId) para soportar multi-negocio.
     * Retorna null si es ADMIN o staff de plataforma (sin tenant), salvo
     * sesión de soporte ({@code impersonando}), donde usa el tenant del JWT.
     */
    public Long getCurrentEmpresaId() {
        Usuario user = getCurrentUser();
        if (user == null) {
            // API key auth: el principal es String (email empresa), no UserDetails.
            // TenantFilter ya cargó el empresaId correcto en TenantContext.
            return TenantContext.get();
        }
        if (isImpersonating()) {
            return extractEmpresaIdFromJwt();
        }
        if (isSesionComprador()) return null;
        if (isAdminIT(user) || isPlatformStaff(user)) return null;
        Long fromJwt = extractEmpresaIdFromJwt();
        // La membresía del negocio del token ya la revisó JwtRequestFilter en esta misma petición.
        return fromJwt != null ? fromJwt : empresaPrincipalVigente(user);
    }

    /** {@code usuario.empresa}, salvo que la persona ya haya salido de ese negocio (membresía no activa) → null. */
    private Long empresaPrincipalVigente(Usuario user) {
        Long empresaId = user.getEmpresaId();
        if (empresaId == null || miembroEmpresaRepository == null) return empresaId;
        return miembroEmpresaRepository.salioDelNegocio(user.getId(), empresaId) ? null : empresaId;
    }

    private Long extractEmpresaIdFromJwt() {
        String jwt = extractRawJwt();
        if (jwt == null) return null;
        try {
            return jwtUtil.extractEmpresaId(jwt);
        } catch (Exception e) {
            return null;
        }
    }

    private String extractRawJwt() {
        try {
            ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs == null) return null;
            String auth = attrs.getRequest().getHeader("Authorization");
            if (auth == null || !auth.startsWith("Bearer ")) return null;
            return auth.substring(7);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * IDOR-vendedor: empresa para endpoints de gestión. La vista global (null) es SOLO para un ADMIN
     * explícito sin impersonar. Cualquier otro usuario sin empresa (vendedor sin negocio, comprador,
     * staff no admin) → 403. Nunca tratar {@code empresaId == null} como "ver todo".
     */
    public Long requireEmpresaIdOrAdmin() {
        if (isAdminIT() && !isImpersonating()) return null;
        return requireEmpresaId();
    }

    /** Empresa del tenant, nunca null (ADMIN impersonando incluido); sin empresa → 403. */
    public Long requireEmpresaId() {
        Long id = getCurrentEmpresaIdOrOwn();
        if (id == null) throw new com.hotclick.exception.EmpresaRequeridaException();
        return id;
    }

    /**
     * True si el JWT actual es la sesión de comprador que el login social da a una cuenta elevada. En esa sesión no
     * cuentan los roles ni el negocio guardados en la base: no es ADMIN, ni staff, ni tiene empresa.
     */
    public boolean isSesionComprador() {
        String jwt = extractRawJwt();
        return jwt != null && jwtUtil.isSesionCompradorToken(jwt);
    }

    /** True si el JWT actual es una sesión de soporte (ver como negocio). */
    public boolean isImpersonating() {
        String jwt = extractRawJwt();
        return jwt != null && jwtUtil.isImpersonationToken(jwt);
    }

    /** True solo si el JWT actual es una sesión de soporte en MODO ESCRITURA (token de 10 min con motivo). */
    public boolean isImpersonationWriteMode() {
        String jwt = extractRawJwt();
        return jwt != null && jwtUtil.isImpersonationToken(jwt) && jwtUtil.isImpersonationWriteMode(jwt);
    }

    /** Motivo con el que se habilitó la escritura en esta sesión de soporte; null si no hay. */
    public String motivoEscrituraSoporte() {
        String jwt = extractRawJwt();
        return jwt == null ? null : jwtUtil.extractMotivoEscritura(jwt);
    }

    /** Id de la sesión de soporte (une inicio, escrituras y fin en la auditoría); null si no hay. */
    public String sesionSoporteActual() {
        String jwt = extractRawJwt();
        return jwt != null && jwtUtil.isImpersonationToken(jwt) ? jwtUtil.extractSesionSoporte(jwt) : null;
    }

    /**
     * Verifica que el usuario autenticado puede acceder al recurso de la empresa indicada.
     * Solo ADMIN pasa siempre (bypass), salvo en impersonación: ahí solo esa empresa.
     * Staff SUPPORT/FINANCE/TRUST no tiene bypass.
     */
    public void assertCanAccess(Long resourceEmpresaId) {
        if (isImpersonating()) {
            Long scopeId = getCurrentEmpresaId();
            if (scopeId == null || !scopeId.equals(resourceEmpresaId)) {
                throw new TenantAccessDeniedException(
                    "Acceso denegado: el recurso pertenece a otra empresa"
                );
            }
            return;
        }
        if (isAdminIT()) return;
        Long scopeId = getCurrentEmpresaId();
        if (scopeId == null || !scopeId.equals(resourceEmpresaId)) {
            throw new TenantAccessDeniedException(
                "Acceso denegado: el recurso pertenece a otra empresa"
            );
        }
    }

    /**
     * Like assertCanAccess but handles nullable resourceEmpresaId.
     * Resources with no empresa (null) are only accessible to ADMIN;
     * any other role is denied to prevent orphaned-resource access.
     */
    public void assertCanAccessNullable(Long resourceEmpresaId) {
        if (resourceEmpresaId == null) {
            if (!isAdminIT() || isImpersonating()) {
                throw new TenantAccessDeniedException("Acceso denegado: recurso sin empresa asignada");
            }
            return;
        }
        assertCanAccess(resourceEmpresaId);
    }

    public boolean isAdminIT() {
        if (isImpersonating() || isSesionComprador()) return false;
        Usuario user = getCurrentUser();
        return user != null && isAdminIT(user);
    }

    public boolean isEmprendedor() {
        if (hasAuthority("ROLE_EMPRENDEDOR")) return true;
        if (isSesionComprador()) return false;
        Usuario user = getCurrentUser();
        if (user == null) return false;
        return user.getRoles().stream()
            .anyMatch(r -> "EMPRENDEDOR".equals(r.getNombreRol()));
    }

    public boolean hasRole(String rolNombre) {
        if (hasAuthority("ROLE_" + rolNombre)) return true;
        // En soporte valen los roles del token (EMPRENDEDOR), no el ADMIN guardado en la base.
        if (isImpersonating() || isSesionComprador()) return false;
        Usuario user = getCurrentUser();
        if (user == null) return false;
        return user.getRoles().stream()
            .anyMatch(r -> rolNombre.equals(r.getNombreRol()));
    }

    /** True si el SecurityContext tiene la authority (ROLE_* o permiso granular). */
    public boolean hasAuthority(String authority) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return false;
        for (GrantedAuthority a : auth.getAuthorities()) {
            if (authority.equals(a.getAuthority())) return true;
        }
        return false;
    }

    public Usuario getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return null;
        Object principal = auth.getPrincipal();
        if (principal instanceof Usuario u) return u;
        if (principal instanceof UserDetails ud) {
            return usuarioRepository.findByCorreo(ud.getUsername()).orElse(null);
        }
        return null;
    }

    public Long getCurrentUserId() {
        Usuario user = getCurrentUser();
        return user != null ? user.getId() : null;
    }

    /** En una visita de soporte, la auditoría queda a nombre del administrador. */
    public Long idActorAuditoria() {
        String jwt = extractRawJwt();
        if (jwt != null && jwtUtil.isImpersonationToken(jwt)) {
            Long original = jwtUtil.extractAdminOriginalId(jwt);
            if (original != null) return original;
        }
        return getCurrentUserId();
    }

    public String correoActorAuditoria() {
        String jwt = extractRawJwt();
        if (jwt != null && jwtUtil.isImpersonationToken(jwt)) {
            String correo = jwtUtil.extractAdminOriginalCorreo(jwt);
            if (correo != null && !correo.isBlank()) return correo;
        }
        Usuario user = getCurrentUser();
        return user != null ? user.getCorreo() : null;
    }

    /**
     * Empresa para crear recursos de tenant.
     * ADMIN y staff de plataforma → siempre null: no crean en un negocio ajeno.
     * Impersonación → tenant del JWT.
     */
    public Long getCurrentEmpresaIdOrOwn() {
        if (isImpersonating()) {
            return getCurrentEmpresaId();
        }
        if (isSesionComprador() || isAdminIT() || isPlatformStaff()) return null;
        return getCurrentEmpresaId();
    }

    private boolean isAdminIT(Usuario user) {
        return user.getRoles().stream()
            .anyMatch(r -> "ADMIN".equals(r.getNombreRol()));
    }

    public boolean isPlatformStaff() {
        if (isImpersonating() || isSesionComprador()) return false;
        Usuario user = getCurrentUser();
        return user != null && isPlatformStaff(user);
    }

    private boolean isPlatformStaff(Usuario user) {
        return user.getRoles().stream()
            .anyMatch(r -> PlatformStaff.esStaff(r.getNombreRol()));
    }
}
