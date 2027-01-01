package com.hotclick.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.TokenRevocadoService;
import com.hotclick.service.SecurityDetectionService;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;
import com.hotclick.utils.Constants;
import com.hotclick.utils.IpEnmascarada;

import java.time.Instant;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

public class JwtRequestFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtRequestFilter.class);

    @Autowired private JwtUtil                jwtUtil;
    @Autowired private UserDetailsService     userDetailsService;
    @Autowired private SecurityAuditService   auditService;
    @Autowired private SecurityDetectionService detectionService;
    @Autowired private Cache<String, UserDetails> userDetailsCache;
    @Autowired private TokenRevocadoService   tokenRevocadoService;
    @Autowired private AuditoriaAdminRegistroService auditoriaAdminRegistroService;
    @Autowired private MiembroEmpresaRepository miembroEmpresaRepository;

    /** Rutas de escritura permitidas en modo solo lectura de «Ver como el negocio». */
    private static final Pattern RUTAS_PERMITIDAS_SOLO_LECTURA =
        Pattern.compile("^/api/impersonacion/\\d+/(finalizar|escritura)$|^/api/auth/logout$");
    private static final Set<String> METODOS_ESCRITURA = Set.of("POST", "PUT", "PATCH", "DELETE");
    private static final String RUTA_CLERK_SYNC = "/api/auth/clerk-sync";
    static final String MSG_SOLO_LECTURA =
        "Modo solo lectura: estás viendo este negocio como soporte. Para hacer cambios, habilitá el modo escritura con un motivo.";
    /**
     * Rutas de la cuenta de la persona, no del negocio: en soporte la persona es el ADMIN, así que cambiarían (o
     * cerrarían) su propia cuenta, o le darían una sesión de otro negocio sin auditoría de soporte. 403 siempre.
     */
    private static final Pattern RUTAS_CUENTA_PROPIA_SOPORTE = Pattern.compile(
        "^/api/auth/(cambiar-negocio|seleccionar-empresa|nuevo-negocio|upgrade-emprendedor|registro-empresa|change-password|cerrar-todas-sesiones)$"
            + "|^/api/auth/2fa(/.*)?$|^/api/auth/webauthn/(register(/.*)?|credentials(/.*)?)$"
            + "|^/api/auth/refresh/sesiones(/.*)?$"
            + "|^/api/cuenta/cierre$|^/api/usuarios/\\d+$|^/api/telegram/vincular$|^/api/equipo-invitaciones/aceptar$");
    static final String CODIGO_CUENTA_PROPIA = "IMPERSONACION_CUENTA_PROPIA";
    static final String MSG_CUENTA_PROPIA =
        "Esto cambia tu propia cuenta, no la del negocio. Salí de «Ver como el negocio» para hacerlo.";

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {

        final String authHeader = request.getHeader("Authorization");

        String username = null;
        String jwt      = null;

        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            jwt = authHeader.substring(7);
            try {
                username = jwtUtil.extractUsername(jwt);
            } catch (ExpiredJwtException e) {
                // Expired token: log for analytics but don't block (public endpoints still accessible)
                log.debug("[JWT] Expired token from ip={}", IpEnmascarada.enmascarar(request.getRemoteAddr()));
                try {
                    auditService.logTokenExpired(request.getRemoteAddr(),
                        request.getHeader("User-Agent"), request.getServletPath());
                } catch (Exception ae) { log.warn("audit error: {}", ae.getMessage()); }
            } catch (JwtException | IllegalArgumentException e) {
                // Invalid/tampered token
                log.debug("[JWT] Invalid token from ip={}: {}", IpEnmascarada.enmascarar(request.getRemoteAddr()), e.getMessage());
                // H-112: en clerk-sync el Bearer es de Clerk (lo valida el endpoint); no es un token propio rechazado.
                if (!esTokenExternoEsperado(request)) {
                    auditarTokenInvalido(request, e);
                }
            }
        }

        if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            try {
                // Single-purpose tokens (2FA step, empresa selection) must not act as full auth
                if (jwtUtil.isTempToken(jwt) || jwtUtil.isEmpresaSelectionToken(jwt)) {
                    chain.doFilter(request, response);
                    return;
                }
                UserDetails userDetails = userDetailsCache.get(username,
                        k -> userDetailsService.loadUserByUsername(k));
                if (!userDetails.isEnabled()) {
                    // Cuenta no activa (estado distinto de 1): no se autentica aunque el JWT sea válido.
                    auditarUsuarioNoActivo(request);
                    chain.doFilter(request, response);
                    return;
                }
                if (jwtUtil.validateToken(jwt, username) && tokenRevocadoService.estaRevocado(jwtUtil.extractJti(jwt))) {
                    log.debug("[JWT] Token revocado (jti) from ip={}", IpEnmascarada.enmascarar(request.getRemoteAddr()));
                    try {
                        auditService.logTokenRejected(request.getRemoteAddr(),
                            request.getHeader("User-Agent"), request.getServletPath(), "TokenRevocado");
                    } catch (Exception ae) { log.warn("audit error: {}", ae.getMessage()); }
                    chain.doFilter(request, response);
                    return;
                }
                if (fueInvalidadoPorCambioDeSesion(userDetails, jwt)) {
                    // P1-02: token emitido antes de un cambio/reset de contraseña.
                    log.debug("[JWT] Token anterior a sesionesInvalidadasEn from ip={}", IpEnmascarada.enmascarar(request.getRemoteAddr()));
                    chain.doFilter(request, response);
                    return;
                }
                if (jwtUtil.validateToken(jwt, username) && !esDeNegocioDelQueSalio(jwt)) {
                    // Soporte: authorities del claim rol (EMPRENDEDOR), no roles de BD del ADMIN.
                    Collection<? extends GrantedAuthority> authorities = userDetails.getAuthorities();
                    if (jwtUtil.isImpersonationToken(jwt)) {
                        String rolJwt = jwtUtil.extractRol(jwt);
                        if (rolJwt != null && !rolJwt.isBlank()) {
                            authorities = List.of(new SimpleGrantedAuthority("ROLE_" + rolJwt));
                        }
                    } else if (jwtUtil.isSesionCompradorToken(jwt)) {
                        // Login social de una cuenta elevada: solo comprador, nunca los roles ni permisos de la BD.
                        authorities = List.of(new SimpleGrantedAuthority("ROLE_" + JwtUtil.ROL_COMPRADOR));
                    }
                    UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                            userDetails, null, authorities);
                    authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                }
            } catch (DisabledException e) {
                // CustomUserDetailsService rechaza las cuentas con estado distinto de 1.
                auditarUsuarioNoActivo(request);
                SecurityContextHolder.clearContext();
            } catch (Exception e) {
                log.error("[JWT] Auth failed for user {}: {}", username, e.toString());
                SecurityContextHolder.clearContext();
            }
        }
        if (SecurityContextHolder.getContext().getAuthentication() != null
                && jwt != null && METODOS_ESCRITURA.contains(request.getMethod())
                && jwtUtil.isImpersonationToken(jwt)) {
            filtrarEscrituraImpersonacion(jwt, request, response, chain);
            return;
        }
        if (SecurityContextHolder.getContext().getAuthentication() != null
                && jwt != null && esRutaVedadaSesionComprador(request) && jwtUtil.isSesionCompradorToken(jwt)) {
            responderSesionComprador(response);
            return;
        }
        chain.doFilter(request, response);
    }

    /**
     * Rutas de cuenta que podrían subir de privilegio o tocar la seguridad de la cuenta: con una sesión de comprador
     * de cuenta elevada (login social) dan 403. Para eso hay que entrar con contraseña (y 2FA).
     */
    private static final Pattern RUTAS_VEDADAS_SESION_COMPRADOR = Pattern.compile(
        "^/api/auth/(cambiar-negocio|mis-negocios|seleccionar-empresa|nuevo-negocio|upgrade-emprendedor"
            + "|registro-empresa|change-password|cerrar-todas-sesiones)$"
            + "|^/api/auth/2fa(/.*)?$|^/api/auth/webauthn/(register(/.*)?|credentials(/.*)?)$"
            + "|^/api/impersonacion(/.*)?$|^/api/cuenta/cierre$|^/api/auth/refresh/sesiones(/.*)?$");
    static final String CODIGO_SESION_COMPRADOR = "SESION_COMPRADOR";
    static final String MSG_SESION_COMPRADOR =
        "Estás como comprador. Para administrar o cambiar la seguridad de tu cuenta, entrá a administrar desde Mi cuenta.";

    static boolean esRutaVedadaSesionComprador(HttpServletRequest request) {
        String ruta = request.getRequestURI().substring(request.getContextPath().length());
        return RUTAS_VEDADAS_SESION_COMPRADOR.matcher(ruta).matches();
    }

    private static void responderSesionComprador(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json");
        response.getWriter().write("{\"success\":false,\"code\":\"" + CODIGO_SESION_COMPRADOR + "\",\"message\":\""
            + MSG_SESION_COMPRADOR + "\"}");
    }

    private void auditarTokenInvalido(HttpServletRequest request, Exception e) {
        try {
            String ip = request.getRemoteAddr();
            auditService.logTokenRejected(ip,
                request.getHeader("User-Agent"),
                request.getServletPath(),
                e.getClass().getSimpleName());
            detectionService.recordInvalidJwt(ip);
        } catch (Exception ae) { log.warn("audit error: {}", ae.getMessage()); }
    }

    /**
     * Rutas donde el Bearer es un token de un proveedor externo que el propio endpoint valida.
     * Que no lo podamos leer como token propio es lo esperado: no se audita como rechazo.
     */
    static boolean esTokenExternoEsperado(HttpServletRequest request) {
        String ruta = request.getRequestURI().substring(request.getContextPath().length());
        return "POST".equals(request.getMethod()) && RUTA_CLERK_SYNC.equals(ruta);
    }

    /** Un JWT válido de una cuenta no activa: se registra en la auditoría de tokens rechazados. */
    private void auditarUsuarioNoActivo(HttpServletRequest request) {
        log.debug("[JWT] Usuario no activo from ip={}", IpEnmascarada.enmascarar(request.getRemoteAddr()));
        try {
            auditService.logTokenRejected(request.getRemoteAddr(),
                request.getHeader("User-Agent"), request.getServletPath(), "UsuarioNoActivo");
        } catch (Exception ae) { log.warn("audit error: {}", ae.getMessage()); }
    }

    /**
     * Soporte en modo lectura: 403 salvo finalizar/escritura/logout. En modo escritura deja
     * pasar (salvo las rutas de la cuenta propia) y audita cada request con el admin original, la empresa, método, ruta y status.
     */
    private void filtrarEscrituraImpersonacion(String jwt, HttpServletRequest request,
                                               HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String ruta = RutaCanonica.de(request.getRequestURI(), request.getContextPath());
        if (ruta == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        if (RUTAS_PERMITIDAS_SOLO_LECTURA.matcher(ruta).matches()) {
            chain.doFilter(request, response);
            return;
        }
        boolean soloLectura = !jwtUtil.isImpersonationWriteMode(jwt);
        // Lo que se anota (auditoría y log) va sin el token; las reglas de arriba y de abajo usan la ruta real.
        String rutaRegistro = RutaLogSegura.enmascarar(ruta);
        if (soloLectura || RUTAS_CUENTA_PROPIA_SOPORTE.matcher(ruta).matches()) {
            try {
                auditoriaAdminRegistroService.registrarEscrituraImpersonacion(
                    jwtUtil.extractAdminOriginalId(jwt), jwtUtil.extractAdminOriginalCorreo(jwt),
                    jwtUtil.extractEmpresaId(jwt), request.getMethod(), rutaRegistro, HttpServletResponse.SC_FORBIDDEN,
                    "IMPERSONACION_ESCRITURA_RECHAZADA", jwtUtil.extractSesionSoporte(jwt), null);
            } catch (Exception ae) {
                log.error("[impersonacion] no se pudo auditar el rechazo {} {}: {}", request.getMethod(), rutaRegistro, ae.toString());
            }
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setCharacterEncoding("UTF-8");
            response.setContentType("application/json");
            response.getWriter().write("{\"success\":false,\"code\":\""
                + (soloLectura ? "IMPERSONACION_SOLO_LECTURA" : CODIGO_CUENTA_PROPIA) + "\",\"message\":\""
                + (soloLectura ? MSG_SOLO_LECTURA : MSG_CUENTA_PROPIA) + "\"}");
            return;
        }
        // Sin registro no hay cambio: el intento se anota antes y, si no se puede, la escritura no se ejecuta.
        try {
            auditoriaAdminRegistroService.registrarEscrituraImpersonacion(
                jwtUtil.extractAdminOriginalId(jwt), jwtUtil.extractAdminOriginalCorreo(jwt),
                jwtUtil.extractEmpresaId(jwt), request.getMethod(), rutaRegistro, HttpServletResponse.SC_ACCEPTED,
                "IMPERSONACION_INTENTO", jwtUtil.extractSesionSoporte(jwt), jwtUtil.extractMotivoEscritura(jwt));
        } catch (Exception ae) {
            log.error("[impersonacion] sin auditoría no se escribe {} {}: {}", request.getMethod(), rutaRegistro, ae.toString());
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setCharacterEncoding("UTF-8");
            response.setContentType("application/json");
            response.getWriter().write("{\"success\":false,\"message\":\"No se pudo registrar el cambio de soporte. Intentá de nuevo.\"}");
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            try {
                auditoriaAdminRegistroService.registrarEscrituraImpersonacion(
                    jwtUtil.extractAdminOriginalId(jwt), jwtUtil.extractAdminOriginalCorreo(jwt),
                    jwtUtil.extractEmpresaId(jwt), request.getMethod(), rutaRegistro, response.getStatus(),
                    "IMPERSONACION_ESCRITURA", jwtUtil.extractSesionSoporte(jwt), jwtUtil.extractMotivoEscritura(jwt));
            } catch (Exception ae) {
                log.error("[impersonacion] no se pudo auditar {} {}: {}", request.getMethod(), rutaRegistro, ae.toString());
            }
        }
    }

    /**
     * El negocio del token es uno del que la persona ya salió: el token no autentica (401). Cubre el que tenía en uso
     * al quitarla y cualquiera emitido antes. Soporte y comprador no dependen de una membresía. Si la consulta falla,
     * el catch del filtro deja la petición sin autenticar.
     */
    private boolean esDeNegocioDelQueSalio(String jwt) {
        if (jwtUtil.isImpersonationToken(jwt) || jwtUtil.isSesionCompradorToken(jwt)) return false;
        Long empresaId = jwtUtil.extractEmpresaId(jwt);
        return empresaId != null && miembroEmpresaRepository.salioDelNegocio(jwtUtil.extractUserId(jwt), empresaId);
    }

    /**
     * Sin jti no se puede revocar un token puntual, pero un cambio/reset de
     * contraseña marca sesionesInvalidadasEn: cualquier token emitido antes
     * de ese instante se trata como revocado aunque no haya expirado.
     */
    private boolean fueInvalidadoPorCambioDeSesion(UserDetails userDetails, String jwt) {
        if (!(userDetails instanceof HotclickUserDetails hud) || hud.getSesionesInvalidadasEn() == null) {
            return false;
        }
        try {
            Instant emitidoEn = jwtUtil.extractIssuedAt(jwt).toInstant();
            // iat tiene precisión de segundos: se compara a segundos para no tumbar el token nuevo.
            Instant cortadoEn = hud.getSesionesInvalidadasEn().atZone(Constants.ZONA_CR).toInstant()
                .truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
            return emitidoEn.isBefore(cortadoEn);
        } catch (Exception e) {
            return true; // P1-02: si no se puede leer iat, no se confía en el token
        }
    }
}
