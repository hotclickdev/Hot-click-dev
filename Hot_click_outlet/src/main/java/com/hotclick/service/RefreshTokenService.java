package com.hotclick.service;
import com.hotclick.utils.Constants;

import com.hotclick.model.RefreshToken;
import com.hotclick.model.Usuario;
import com.hotclick.repository.RefreshTokenRepository;
import com.hotclick.security.EtiquetaDispositivo;
import com.hotclick.security.SecurityEventSeverity;
import com.hotclick.security.SecurityEventType;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class RefreshTokenService {

    public static final String COOKIE_NAME = "hotclick_refresh";
    public static final String COOKIE_PATH = "/api/auth/refresh";

    private static final long REFRESH_EXPIRY_DAYS = 30L;
    private static final Duration COOKIE_MAX_AGE = Duration.ofDays(REFRESH_EXPIRY_DAYS);

    @Autowired
    private RefreshTokenRepository repo;

    @Autowired
    private SecurityAuditService auditService;

    /** H-41: dispositivos con sesión abierta a la vez. Al entrar en uno más se cierra solo el más viejo. */
    public static final int MAX_SESIONES = 5;

    public static final String MOTIVO_ROTADO = "ROTADO";
    public static final String MOTIVO_LOGOUT = "LOGOUT";
    public static final String MOTIVO_LIMITE = "LIMITE_DISPOSITIVOS";
    /** Mismo valor que escribe {@code RefreshTokenRepository.revokeAllByUsuario}. */
    public static final String MOTIVO_TODAS = "TODAS";
    /** El usuario cerró esa sesión desde la lista de «Sesiones abiertas». */
    public static final String MOTIVO_CERRADA = "CERRADA_POR_USUARIO";
    /** Código en el 401 del refresh para que el SPA explique por qué se cerró la sesión. */
    public static final String CODIGO_OTRO_DISPOSITIVO = "SESION_OTRO_DISPOSITIVO";

    /** El refresh token se cerró porque el usuario entró desde más de {@link #MAX_SESIONES} dispositivos. */
    public static class SesionCerradaPorOtroDispositivoException extends IllegalStateException {
        public SesionCerradaPorOtroDispositivoException() {
            super("Tu sesión se cerró porque entraste desde otro dispositivo.");
        }
    }

    @Transactional
    public RefreshToken crear(Usuario usuario) {
        return crear(usuario, null);
    }

    /**
     * Nueva sesión de refresh (login, passkey, nuevo negocio; P1-03: atada al negocio elegido en cambiar-negocio /
     * seleccionar-empresa). H-41: ya no cierra todas las demás. Reemplaza la sesión de este mismo navegador (cookie
     * presente) y, si quedan {@link #MAX_SESIONES} o más abiertas, cierra las más viejas hasta dejar lugar a la nueva.
     */
    @Transactional
    public RefreshToken crear(Usuario usuario, Long empresaActivaId) {
        LocalDateTime now = LocalDateTime.now(Constants.ZONA_CR);
        revocarSesionDeEsteNavegador(usuario, now);
        List<RefreshToken> activas = repo.findActivasByUsuario(usuario, now);
        int sobran = Math.max(0, activas.size() - (MAX_SESIONES - 1));
        List<Long> desplazadas = activas.subList(0, sobran).stream().map(RefreshToken::getId).toList();
        if (!desplazadas.isEmpty()) {
            repo.revocarPorIds(desplazadas, MOTIVO_LIMITE, now);
            auditLimiteDispositivos(usuario, desplazadas.size());
        }
        return persistNew(usuario, empresaActivaId);
    }

    /** Evento informativo (severidad LOW → log INFO) cuando el límite de dispositivos cierra sesiones viejas. */
    private void auditLimiteDispositivos(Usuario usuario, int cerradas) {
        try {
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            HttpServletRequest request = attrs == null ? null : attrs.getRequest();
            auditService.log(
                SecurityEventType.LOGOUT,
                SecurityEventSeverity.LOW,
                usuario != null ? usuario.getId() : null,
                usuario != null ? usuario.getCorreo() : null,
                auditService.getIp(request),
                auditService.getUa(request),
                request != null ? request.getRequestURI() : null,
                Map.of("reason", MOTIVO_LIMITE, "sesionesCerradas", cerradas));
        } catch (RuntimeException e) {
            // La auditoría nunca bloquea el inicio de sesión.
            org.slf4j.LoggerFactory.getLogger(RefreshTokenService.class).warn("audit error: {}", e.getMessage());
        }
    }

    /**
     * Rotación: revoca el token presentado y emite uno nuevo.
     * Si el token ya estaba revocado y aún no expiró → reuso (posible robo):
     * se revoca toda la familia del usuario y se audita.
     */
    @Transactional
    public RefreshToken rotar(String rawToken, HttpServletRequest request) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalStateException("Sesión expirada. Iniciá sesión de nuevo.");
        }
        String hash = hashToken(rawToken);
        RefreshToken existing = repo.findByToken(hash)
                .orElseThrow(() -> new IllegalStateException("Sesión expirada. Iniciá sesión de nuevo."));

        if (existing.isRevoked() && !existing.isExpired() && MOTIVO_LIMITE.equals(existing.getMotivoRevocacion())) {
            // H-41: lo cerró el límite de dispositivos, no es un robo; no se tocan las otras sesiones.
            throw new SesionCerradaPorOtroDispositivoException();
        }
        if (existing.isRevoked() && !existing.isExpired() && MOTIVO_CERRADA.equals(existing.getMotivoRevocacion())) {
            // La cerró su dueño desde otro equipo: tampoco es reuso.
            throw new IllegalStateException("Cerraste esta sesión desde otro equipo. Iniciá sesión de nuevo.");
        }
        if (existing.isRevoked() && !existing.isExpired()) {
            Usuario usuario = existing.getUsuario();
            LocalDateTime now = LocalDateTime.now(Constants.ZONA_CR);
            repo.revokeAllByUsuario(usuario, now);
            auditReuse(usuario, request);
            throw new IllegalStateException("Sesión inválida. Iniciá sesión de nuevo.");
        }
        if (!existing.isValid()) {
            throw new IllegalStateException("Sesión expirada. Iniciá sesión de nuevo.");
        }

        marcarRevocado(existing, MOTIVO_ROTADO, LocalDateTime.now(Constants.ZONA_CR));
        return persistNew(existing.getUsuario(), existing.getEmpresaActivaId());
    }

    /** Sesión abierta tal como se le muestra a su dueño. No lleva el token ni su hash. */
    public record SesionAbierta(Long id, String dispositivo, String ultimaActividad, boolean actual) {}

    /** Sesiones vivas del usuario, la más reciente primero. {@code rawActual} es la cookie de este equipo. */
    @Transactional(readOnly = true)
    public List<SesionAbierta> listarAbiertas(Usuario usuario, String rawActual) {
        String hashActual = rawActual == null ? null : hashToken(rawActual);
        return repo.findActivasByUsuario(usuario, LocalDateTime.now(Constants.ZONA_CR)).stream()
            .map(rt -> new SesionAbierta(
                rt.getId(),
                rt.getDispositivo(),
                // Cada renovación emite una fila nueva, así que su emisión es la última actividad.
                rt.getExpiresAt().minusDays(REFRESH_EXPIRY_DAYS).atZone(Constants.ZONA_CR).toOffsetDateTime().toString(),
                rt.getToken().equals(hashActual)))
            .sorted((a, b) -> Long.compare(b.id(), a.id()))
            .toList();
    }

    /** Cierra una sesión propia. False si no existe, no es del usuario o ya no estaba abierta. */
    @Transactional
    public boolean cerrarUna(Usuario usuario, Long id) {
        LocalDateTime now = LocalDateTime.now(Constants.ZONA_CR);
        boolean abierta = repo.findActivasByUsuario(usuario, now).stream().anyMatch(rt -> rt.getId().equals(id));
        if (abierta) {
            repo.revocarPorIds(List.of(id), MOTIVO_CERRADA, now);
        }
        return abierta;
    }

    @Transactional(readOnly = true)
    public RefreshToken validar(String rawToken) {
        return repo.findByToken(hashToken(rawToken))
                .filter(RefreshToken::isValid)
                .orElseThrow(() -> new IllegalStateException("Sesión expirada. Iniciá sesión de nuevo."));
    }

    /** Cierre de sesión: revoca solo la sesión presentada (las de otros dispositivos siguen abiertas). */
    @Transactional
    public void revocar(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) return;
        repo.findByToken(hashToken(rawToken))
            .filter(rt -> !rt.isRevoked())
            .ifPresent(rt -> marcarRevocado(rt, MOTIVO_LOGOUT, LocalDateTime.now(Constants.ZONA_CR)));
    }

    /**
     * Solo se llama dentro de métodos {@code @Transactional} con {@code rt} recién leído del repositorio (entidad
     * gestionada): Hibernate escribe el cambio al cerrar la transacción, sin un save aparte.
     */
    private static void marcarRevocado(RefreshToken rt, String motivo, LocalDateTime now) {
        rt.setRevokedAt(now);
        rt.setMotivoRevocacion(motivo);
    }

    /**
     * Mismo navegador que vuelve a entrar o cambia de negocio: su sesión anterior se reemplaza (como una rotación),
     * así no ocupa un lugar de los {@link #MAX_SESIONES}. Solo si la cookie es de este mismo usuario y sigue viva.
     */
    private void revocarSesionDeEsteNavegador(Usuario usuario, LocalDateTime now) {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        String raw = attrs == null ? null : readCookie(attrs.getRequest());
        if (raw == null || usuario == null || usuario.getId() == null) return;
        repo.findByToken(hashToken(raw))
            .filter(RefreshToken::isValid)
            .filter(rt -> rt.getUsuario() != null && usuario.getId().equals(rt.getUsuario().getId()))
            .ifPresent(rt -> marcarRevocado(rt, MOTIVO_ROTADO, now));
    }

    /**
     * Sesión de comprador de una cuenta elevada (login social): no lleva refresh token. Se cierra la sesión de refresh
     * que este navegador tuviera de esa misma cuenta y se borra la cookie, así el refresh nunca reconstruye los roles
     * altos a partir de un login social.
     */
    @Transactional
    public void cerrarSesionDeEsteNavegador(Usuario usuario) {
        revocarSesionDeEsteNavegador(usuario, LocalDateTime.now(Constants.ZONA_CR));
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs != null) clearCookie(attrs.getResponse());
    }

    @Transactional
    public void revocarTodosDeUsuario(Usuario usuario) {
        if (usuario == null) return;
        repo.revokeAllByUsuario(usuario, LocalDateTime.now(Constants.ZONA_CR));
    }

    public String readCookie(HttpServletRequest request) {
        if (request == null || request.getCookies() == null) return null;
        for (Cookie cookie : request.getCookies()) {
            if (COOKIE_NAME.equals(cookie.getName())) {
                String value = cookie.getValue();
                return (value == null || value.isBlank()) ? null : value;
            }
        }
        return null;
    }

    public void writeCookie(HttpServletResponse response, String rawToken) {
        if (response == null || rawToken == null || rawToken.isBlank()) return;
        response.addHeader(HttpHeaders.SET_COOKIE, buildCookie(rawToken, COOKIE_MAX_AGE).toString());
    }

    public void clearCookie(HttpServletResponse response) {
        if (response == null) return;
        response.addHeader(HttpHeaders.SET_COOKIE, buildCookie("", Duration.ZERO).toString());
    }

    /** SHA-256 hex del valor en claro. Usado por findByToken. */
    public static String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }

    private RefreshToken persistNew(Usuario usuario, Long empresaActivaId) {
        String raw = UUID.randomUUID().toString();
        RefreshToken rt = new RefreshToken();
        rt.setToken(hashToken(raw));
        rt.setRawToken(raw);
        rt.setUsuario(usuario);
        rt.setEmpresaActivaId(empresaActivaId);
        rt.setDispositivo(dispositivoDeEstaPeticion());
        rt.setExpiresAt(LocalDateTime.now(Constants.ZONA_CR).plusDays(REFRESH_EXPIRY_DAYS));
        RefreshToken saved = repo.save(rt);
        saved.setRawToken(raw);
        attachCookieToCurrentResponse(raw);
        return saved;
    }

    private static String dispositivoDeEstaPeticion() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs == null ? null : EtiquetaDispositivo.de(attrs.getRequest().getHeader(HttpHeaders.USER_AGENT));
    }

    private void attachCookieToCurrentResponse(String rawToken) {
        ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs == null) return;
        writeCookie(attrs.getResponse(), rawToken);
    }

    private ResponseCookie buildCookie(String value, Duration maxAge) {
        return ResponseCookie.from(COOKIE_NAME, value)
                .httpOnly(true)
                .secure(requestIsSecure())
                .sameSite("Strict")
                .path(COOKIE_PATH)
                .maxAge(maxAge)
                .build();
    }

    /** HTTPS (o X-Forwarded-Proto=https detrás de Nginx). En http://localhost queda sin Secure. */
    private boolean requestIsSecure() {
        ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs == null) return true;
        return attrs.getRequest().isSecure();
    }

    private void auditReuse(Usuario usuario, HttpServletRequest request) {
        auditService.log(
                SecurityEventType.TOKEN_REJECTED,
                SecurityEventSeverity.HIGH,
                usuario != null ? usuario.getId() : null,
                usuario != null ? usuario.getCorreo() : null,
                auditService.getIp(request),
                auditService.getUa(request),
                "/api/auth/refresh",
                Map.of("reason", "refresh_token_reuse")
        );
    }

    @Scheduled(cron = "0 30 4 * * *", zone = Constants.ZONA_CR_ID)
    @SchedulerLock(name = "refresh_token_cleanup", lockAtMostFor = "PT10M", lockAtLeastFor = "PT5M")
    @Transactional
    public void limpiarExpirados() {
        repo.deleteExpired(LocalDateTime.now(Constants.ZONA_CR));
        repo.deleteRevoked(LocalDateTime.now(Constants.ZONA_CR).minusHours(24));
    }
}
