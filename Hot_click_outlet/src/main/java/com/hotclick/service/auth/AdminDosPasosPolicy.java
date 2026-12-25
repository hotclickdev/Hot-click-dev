package com.hotclick.service.auth;

import com.hotclick.model.Usuario;
import com.hotclick.service.WebAuthnService;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Verificación en dos pasos obligatoria para cuentas de administración de la plataforma (ADMIN y staff, el mismo
 * conjunto que {@link ClerkSyncService#cuentaElevada}). APAGADA por defecto: solo se enciende con
 * {@code hotclick.seguridad.admin-2fa-obligatorio.enabled=true} y la aprobación del dueño.
 *
 * <p>Encendida, una cuenta ADMIN sin segundo factor que entra con contraseña no recibe sesión ADMIN: recibe la sesión
 * de comprador ({@code cuentaElevada=ADMIN}) y sube a ADMIN por el flujo ya existente de «Entrar como administrador»
 * ({@code /api/auth/elevar/*}), que enrola la app de autenticación tras un código al correo y entrega los códigos de
 * recuperación. Nadie queda fuera: el enrolamiento forzado ocurre al siguiente inicio de sesión. Su refresh token
 * deja de renovar la sesión ADMIN (se revoca y debe volver a entrar).
 *
 * <p>Cumple quien ya tiene un segundo factor activo (app TOTP o correo) o una llave de seguridad/passkey registrada:
 * el login ya se lo pide. Escapes documentados: periodo de gracia ({@code gracia-hasta}, fecha ISO, inclusive) y lista
 * de excepción de emergencia por id de usuario ({@code excepciones}); ambos se registran en el log en cada uso.
 */
@Component
public class AdminDosPasosPolicy {

    private static final Logger log = LoggerFactory.getLogger(AdminDosPasosPolicy.class);

    @Value("${hotclick.seguridad.admin-2fa-obligatorio.enabled:false}")
    boolean activo;

    /** Fecha ISO (yyyy-MM-dd). Hasta ese día inclusive solo se avisa en el log. Vacía: sin gracia. */
    @Value("${hotclick.seguridad.admin-2fa-obligatorio.gracia-hasta:}")
    String graciaHasta = "";

    /** Ids de usuario separados por coma. Solo para emergencias; cada uso queda en el log. */
    @Value("${hotclick.seguridad.admin-2fa-obligatorio.excepciones:}")
    String excepciones = "";

    @Autowired private WebAuthnService webAuthnService;

    /**
     * true si esta cuenta debe completar el segundo factor antes de recibir sesión ADMIN. Con el interruptor
     * apagado siempre devuelve false y no consulta nada.
     */
    public boolean exigeSegundoFactor(Usuario usuario) {
        if (!activo || usuario == null) return false;
        if (!ClerkSyncService.ELEVADA_ADMIN.equals(ClerkSyncService.cuentaElevada(usuario))) return false;
        if (cumple(usuario)) return false;
        if (idsExcepcion().contains(usuario.getId())) {
            log.warn("[admin-2fa] excepción de emergencia aplicada userId={}", usuario.getId());
            return false;
        }
        if (enGracia()) {
            log.warn("[admin-2fa] cuenta ADMIN sin segundo factor en periodo de gracia userId={} graciaHasta={}",
                usuario.getId(), graciaHasta);
            return false;
        }
        return true;
    }

    private boolean cumple(Usuario usuario) {
        if (Boolean.TRUE.equals(usuario.getTwoFactorEnabled())) return true;
        return usuario.getCorreo() != null && webAuthnService.tieneCredenciales(usuario.getCorreo());
    }

    private boolean enGracia() {
        if (graciaHasta == null || graciaHasta.isBlank()) return false;
        try {
            return !LocalDate.now(Constants.ZONA_CR).isAfter(LocalDate.parse(graciaHasta.trim()));
        } catch (DateTimeParseException e) {
            // Fecha mal escrita: sin gracia. No deja a nadie fuera, porque el ADMIN sin 2FA sigue pudiendo enrolarse.
            log.error("[admin-2fa] gracia-hasta inválida, se ignora");
            return false;
        }
    }

    private Set<Long> idsExcepcion() {
        if (excepciones == null || excepciones.isBlank()) return Set.of();
        return Arrays.stream(excepciones.split(","))
            .map(String::trim)
            .filter(s -> s.matches("\\d+"))
            .map(Long::valueOf)
            .collect(Collectors.toUnmodifiableSet());
    }
}
