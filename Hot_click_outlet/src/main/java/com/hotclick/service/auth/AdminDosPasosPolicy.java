package com.hotclick.service.auth;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Usuario;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.WebAuthnService;
import com.hotclick.utils.Constants;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Verificación en dos pasos obligatoria para cuentas de administración de la plataforma (ADMIN y staff, el mismo
 * conjunto que {@link ClerkSyncService#cuentaElevada}). APAGADA por defecto: solo se enciende con
 * {@code hotclick.seguridad.admin-2fa-obligatorio.enabled=true} y la aprobación del dueño.
 *
 * <p>Encendida, una cuenta ADMIN sin segundo factor que entra con contraseña no recibe sesión ADMIN: recibe la sesión
 * de comprador ({@code cuentaElevada=ADMIN}) y sube a ADMIN por el flujo ya existente de «Entrar como administrador»
 * ({@code /api/auth/elevar/*}), que enrola la app de autenticación tras un código al correo y entrega los códigos de
 * recuperación. Nadie queda fuera: el enrolamiento forzado ocurre al siguiente inicio de sesión. Todo otro emisor de
 * tokens con sesión previa (refresh, cambiar o seleccionar negocio, alta de negocio, upgrade a emprendedor) corta la
 * sesión con {@link #cortarSiExige}: revoca la familia de refresh, limpia la cookie y responde 401.
 *
 * <p>Cumple quien ya tiene la app (TOTP) activa o una llave de seguridad/passkey registrada: el login ya se lo pide.
 * El código por correo solo no alcanza (fase 2): esa cuenta confirma su código y recibe la sesión de comprador para
 * enrolar la app. Durante la gracia el panel avisa la fecha límite ({@link #avisoDeGracia}). Escapes documentados: periodo de gracia ({@code gracia-hasta}, fecha ISO, inclusive; al
 * encender, la fecha de encendido + 7 días) y lista de excepción de emergencia por id de usuario
 * ({@code excepciones}); cada uso queda en el log solo con el id.
 */
@Component
public class AdminDosPasosPolicy {

    private static final Logger log = LoggerFactory.getLogger(AdminDosPasosPolicy.class);
    private static final Pattern ID_VALIDO = Pattern.compile("\\d{1,18}");
    static final String MSG_SESION = "Sesión expirada. Iniciá sesión de nuevo.";

    @Value("${hotclick.seguridad.admin-2fa-obligatorio.enabled:false}")
    boolean activo;

    /** Fecha ISO (yyyy-MM-dd). Hasta ese día inclusive solo se avisa en el log. Vacía o inválida: sin gracia. */
    @Value("${hotclick.seguridad.admin-2fa-obligatorio.gracia-hasta:}")
    String graciaHasta = "";

    /** Ids de usuario separados por coma. Solo para emergencias; cada uso queda en el log. */
    @Value("${hotclick.seguridad.admin-2fa-obligatorio.excepciones:}")
    String excepciones = "";

    @Autowired private WebAuthnService webAuthnService;
    @Autowired private RefreshTokenService refreshTokenService;

    /** Estado de la gracia, sin valores de configuración. */
    enum Gracia { SIN_GRACIA, VIGENTE, VENCIDA, INVALIDA }

    /** Línea única al arrancar con el estado efectivo. No repite ids ni valores de configuración. */
    @PostConstruct
    void registrarEstado() {
        log.info("[admin-2fa] {}", describirEstado());
    }

    String describirEstado() {
        Excepciones ex = parsearExcepciones();
        return "2FA obligatorio ADMIN: " + (activo ? "ENCENDIDO" : "APAGADO")
            + "; gracia: " + estadoGracia().name()
            + "; excepciones: " + ex.ids().size()
            + (ex.invalidas() > 0 ? " (" + ex.invalidas() + " entradas inválidas ignoradas)" : "");
    }

    /**
     * true si esta cuenta debe completar el segundo factor antes de recibir sesión ADMIN. Con el interruptor
     * apagado siempre devuelve false y no consulta nada.
     */
    public boolean exigeSegundoFactor(Usuario usuario) {
        if (!activo || usuario == null) return false;
        if (!ClerkSyncService.ELEVADA_ADMIN.equals(ClerkSyncService.cuentaElevada(usuario))) return false;
        if (cumple(usuario)) return false;
        if (usuario.getId() != null && parsearExcepciones().ids().contains(usuario.getId())) {
            log.warn("[admin-2fa] excepción de emergencia aplicada userId={}", usuario.getId());
            return false;
        }
        if (estadoGracia() == Gracia.VIGENTE) {
            log.warn("[admin-2fa] cuenta ADMIN sin segundo factor en periodo de gracia userId={}", usuario.getId());
            return false;
        }
        return true;
    }

    /**
     * Para emisores de tokens con sesión previa: si la política exige el segundo factor, revoca toda la familia de
     * refresh de la cuenta, limpia la cookie y devuelve el 401 a responder. null si puede seguir.
     */
    public ResponseEntity<ResponseDTO> cortarSiExige(Usuario usuario, HttpServletResponse response, String origen) {
        if (!exigeSegundoFactor(usuario)) return null;
        log.info("[admin-2fa] sesión cortada en {} para ADMIN sin segundo factor userId={}", origen, usuario.getId());
        refreshTokenService.revocarTodosDeUsuario(usuario);
        if (response != null) refreshTokenService.clearCookie(response);
        return ResponseEntity.status(401).body(ResponseDTO.error(MSG_SESION));
    }

    /** Interruptor encendido (con gracia o sin ella). Evita recargar la cuenta cuando está apagado. */
    public boolean encendida() {
        return activo;
    }

    /**
     * Último día de gracia si a esta cuenta hay que avisarle en la app que active el segundo factor; vacío si el
     * interruptor está apagado, la cuenta cumple o está exceptuada, o la gracia no está vigente.
     */
    public Optional<LocalDate> avisoDeGracia(Usuario usuario) {
        if (!esAdminAlcanzado(usuario) || estadoGracia() != Gracia.VIGENTE || cumple(usuario)) return Optional.empty();
        if (usuario.getId() != null && parsearExcepciones().ids().contains(usuario.getId())) return Optional.empty();
        return Optional.of(LocalDate.parse(graciaHasta.trim()));
    }

    /** true si quitar la app (TOTP) dejaría a esta cuenta ADMIN sin segundo factor fuerte. */
    public boolean impideQuitarApp(Usuario usuario) {
        return esAdminAlcanzado(usuario) && !tienePasskey(usuario);
    }

    /**
     * Una cuenta ADMIN que solo tiene el código por correo no cumple: puede enrolar la app encima, sin quitar el
     * correo. Con el interruptor apagado, ese enrolamiento sigue rechazado (409).
     */
    public boolean puedeEnrolarAppSobreCorreo(Usuario usuario) {
        return esAdminAlcanzado(usuario) && soloCorreo(usuario) && !tienePasskey(usuario);
    }

    /**
     * true si el código por correo NO basta para dar sesión ADMIN a esta cuenta: política exigible (encendida, sin
     * gracia vigente ni excepción) sobre una cuenta ADMIN. Aunque tenga app o passkey, verificar con el correo no
     * prueba ese factor fuerte (la contraseña se recupera por el mismo correo): recibe sesión de comprador y sube con
     * la app en {@code /elevar/verificar}. Apagada devuelve false sin consultar nada.
     */
    public boolean correoNoBasta(Usuario usuario) {
        if (!activo || usuario == null) return false;
        if (!ClerkSyncService.ELEVADA_ADMIN.equals(ClerkSyncService.cuentaElevada(usuario))) return false;
        if (usuario.getId() != null && parsearExcepciones().ids().contains(usuario.getId())) return false;
        return estadoGracia() != Gracia.VIGENTE;
    }

    /** Al enrolar la primera app de una cuenta ADMIN se cortan las sesiones abiertas antes, nacidas sin ese factor. */
    public boolean cortaSesionesAlEnrolar(Usuario usuario) {
        return esAdminAlcanzado(usuario);
    }

    /**
     * H3: la primera app de una cuenta ADMIN pide un código fresco al correo, además de la contraseña. Rige también en
     * la gracia y para las cuentas exceptuadas: justo ahí una contraseña robada alcanzaba para enrolar una app ajena.
     */
    public boolean exigeCodigoCorreoAlEnrolar(Usuario usuario) {
        return esAdminAlcanzado(usuario);
    }

    /**
     * R1: una cuenta ADMIN con passkey ya tiene segundo factor aunque {@code twoFactorEnabled} sea false; no enrola una
     * app desde la sesión de comprador, que se obtiene sin usar esa llave. Apagada devuelve false sin consultar nada.
     */
    public boolean passkeyImpideEnrolarApp(Usuario usuario) {
        return esAdminAlcanzado(usuario) && tienePasskey(usuario);
    }

    private boolean esAdminAlcanzado(Usuario usuario) {
        return activo && usuario != null
            && ClerkSyncService.ELEVADA_ADMIN.equals(ClerkSyncService.cuentaElevada(usuario));
    }

    /** Factor fuerte: app TOTP o passkey. El código por correo no cuenta: la contraseña se recupera por ese correo. */
    private boolean cumple(Usuario usuario) {
        if (Boolean.TRUE.equals(usuario.getTwoFactorEnabled()) && !soloCorreo(usuario)) return true;
        return tienePasskey(usuario);
    }

    /** Las cuentas antiguas con 2FA activo y sin métodos guardados usan TOTP: no entran acá. */
    private static boolean soloCorreo(Usuario usuario) {
        return usuario.hasEmailOtpEnabled() && !usuario.hasTotpEnabled();
    }

    /**
     * La passkey solo cuenta para el rol ADMIN: es el único al que el login con contraseña se la pide
     * ({@code AuthCredentialLoginHandler}). Un staff con passkey y sin 2FA no la usa al entrar, así que no cumple.
     */
    private boolean tienePasskey(Usuario usuario) {
        boolean rolAdmin = usuario.getRoles().stream().anyMatch(r -> Constants.ROL_ADMIN.equals(r.getNombreRol()));
        return rolAdmin && usuario.getCorreo() != null && webAuthnService.tieneCredenciales(usuario.getCorreo());
    }

    Gracia estadoGracia() {
        if (graciaHasta == null || graciaHasta.isBlank()) return Gracia.SIN_GRACIA;
        try {
            LocalDate hasta = LocalDate.parse(graciaHasta.trim());
            return LocalDate.now(Constants.ZONA_CR).isAfter(hasta) ? Gracia.VENCIDA : Gracia.VIGENTE;
        } catch (DateTimeParseException e) {
            // Mal escrita: sin gracia. No deja a nadie fuera, porque el ADMIN sin 2FA sigue pudiendo enrolarse.
            return Gracia.INVALIDA;
        }
    }

    private record Excepciones(Set<Long> ids, int invalidas) {}

    /** Solo ids de 1 a 18 dígitos; lo demás se ignora y solo se cuenta (nunca se repite el valor). */
    private Excepciones parsearExcepciones() {
        if (excepciones == null || excepciones.isBlank()) return new Excepciones(Set.of(), 0);
        Set<Long> ids = new HashSet<>();
        int invalidas = 0;
        for (String parte : excepciones.split(",")) {
            String s = parte.trim();
            if (s.isEmpty()) continue;
            if (ID_VALIDO.matcher(s).matches()) ids.add(Long.valueOf(s));
            else invalidas++;
        }
        return new Excepciones(Set.copyOf(ids), invalidas);
    }
}
