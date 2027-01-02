package com.hotclick.service.auth;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Usuario;
import com.hotclick.service.OtpService;
import com.hotclick.service.ResendEmailService;
import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.SesionesUsuarioService;
import com.hotclick.service.TwoFactorService;
import com.hotclick.service.UsuarioService;
import com.hotclick.service.email.EmailLayoutHelper;
import com.hotclick.utils.Constants;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

@Service
public class AuthTotpSetupHandler {

    @Autowired private UsuarioService              usuarioService;
    @Autowired private TwoFactorService            twoFactorService;
    @Autowired private PasswordEncoder             passwordEncoder;
    @Autowired private AuthSupport                 authSupport;
    @Autowired private AdminDosPasosPolicy         adminDosPasosPolicy;
    @Autowired private SesionesUsuarioService      sesionesUsuarioService;
    @Autowired private OtpService                  otpService;
    @Autowired private SecurityAuditService        securityAuditService;
    @Autowired private ResendEmailService          resendEmailService;
    @Autowired private EmailLayoutHelper           layout;
    @Autowired(required = false) private PlatformTransactionManager txManager;

    private static final Logger log = LoggerFactory.getLogger(AuthTotpSetupHandler.class);

    static final String METODO_AUDITORIA_APP = "ACTIVAR_TOTP";
    static final String METODO_AUDITORIA_CORREO = "ACTIVAR_TOTP_CORREO";
    static final String MSG_CODIGO_CORREO_REQUERIDO = "Escribí también el código que te enviamos al correo.";
    static final String MSG_CODIGO_CORREO_INVALIDO =
        "El código del correo es incorrecto o venció. Si venció, cerrá esta ventana y empezá de nuevo para recibir otro.";

    static final String MSG_APP_OBLIGATORIA =
        "La verificación en dos pasos es obligatoria para administradores. Registrá una llave de seguridad antes de desactivar la app.";

    /**
     * La cuenta con roles, solo con la política ADMIN encendida (apagada no consulta nada). Se recarga porque
     * {@code usuarioFromRequest} no trae los roles y leerlos fuera de la transacción falla.
     */
    private Optional<Usuario> cuentaParaPolitica(Usuario usuario) {
        return adminDosPasosPolicy.encendida() ? usuarioService.buscarPorIdConRoles(usuario.getId()) : Optional.empty();
    }

    /**
     * Primera app de una cuenta ADMIN con la política encendida (H3): además de la contraseña pide un código al correo,
     * avisa, audita y corta las sesiones abiertas antes. En cualquier otro caso el enrolamiento sigue igual.
     */
    private boolean esPrimeraAppAdmin(Usuario usuario) {
        return !usuario.hasTotpEnabled()
            && cuentaParaPolitica(usuario).filter(adminDosPasosPolicy::exigeCodigoCorreoAlEnrolar).isPresent();
    }

    /** Se reutiliza el tipo 2FA_LOGIN (5 min), igual que «Entrar como administrador». false si no se pudo enviar. */
    private boolean enviarCodigoCorreo(Usuario usuario) {
        try {
            otpService.enviarOtp(usuario, Constants.OTP_TIPO_2FA_LOGIN);
        } catch (RuntimeException e) {
            log.warn("[2FA/setup] envío de código falló: {}", e.getClass().getSimpleName());
            return false;
        }
        AuthAuditSupport.run(log, () -> securityAuditService.logOtpSent(usuario.getId(), usuario.getCorreo(), "/api/auth/2fa/setup"));
        return true;
    }

    /** Canjea el código del correo. null si es válido; si no, cuenta el fallo, lo audita y devuelve el 401. */
    private ResponseEntity<ResponseDTO> rechazoCodigoCorreo(Usuario usuario, String codigo, HttpServletRequest request) {
        try {
            otpService.marcarUsado(otpService.verificarOtp(usuario, Constants.OTP_TIPO_2FA_LOGIN, codigo.trim()));
            return null;
        } catch (RuntimeException e) {
            authSupport.registrarFalloCredencial(usuario.getId(), request);
            AuthAuditSupport.run(log, () -> securityAuditService.log2FAFailed(
                usuario.getId(), usuario.getCorreo(), request, METODO_AUDITORIA_CORREO));
            return ResponseEntity.status(401).body(ResponseDTO.error(MSG_CODIGO_CORREO_INVALIDO));
        }
    }

    /**
     * Tras guardar la primera app de un ADMIN: auditoría, aviso y la sesión nueva de este navegador en {@code auth}.
     * H6: si la sesión nueva falla no se pierde la respuesta con los códigos de recuperación, que no se pueden volver a
     * mostrar; sin {@code auth}, la persona vuelve a entrar.
     */
    private void cerrarEnrolamientoAdmin(Usuario usuario, HttpServletRequest request, Map<String, Object> datos) {
        AuthAuditSupport.run(log, () -> securityAuditService.log2FAEnabled(
            usuario.getId(), usuario.getCorreo(), request, METODO_AUDITORIA_APP));
        AvisoSeguridadCorreo.enviar(resendEmailService, layout, log, usuario, "Activaste una app de autenticación",
            "Se activó una app de autenticación (TOTP) en tu cuenta de administración y se cerraron las demás sesiones.");
        try {
            usuarioService.buscarPorIdConRoles(usuario.getId())
                .ifPresent(cuenta -> datos.put("auth", authSupport.buildAuthResponse(cuenta)));
        } catch (RuntimeException e) {
            log.error("[2FA/activate] app activada sin sesión nueva userId={}: {}", usuario.getId(), e.getClass().getSimpleName());
        }
    }

    /** Genera los códigos de recuperación, guarda sus hashes en la cuenta (sin persistirla) y devuelve los planos. */
    private List<String> nuevosCodigosRecuperacion(Usuario usuario) {
        List<String> planos = twoFactorService.generateRecoveryCodes();
        List<String> hashes = planos.stream()
            .map(c -> passwordEncoder.encode(twoFactorService.normalizeRecoveryCode(c)))
            .collect(Collectors.toList());
        usuario.setRecoveryCodes(twoFactorService.codesToJson(hashes));
        return planos;
    }

    private static final String MSG_CONTRASENA_REQUERIDA =
        "Ingresá tu contraseña actual para configurar el 2FA";
    /** Mismo cuerpo para contraseña mala y código malo: no revela cuál de los dos falló. */
    static final String MSG_DISABLE_CREDENCIALES = "Contraseña o código incorrecto";

    /**
     * Configurar el 2FA exige siempre la contraseña actual, con el 2FA activo o no: sin esto, una sesión
     * robada podía armar un segundo factor propio. Con la app (TOTP) ya activa pide además el código vigente.
     * El secreto nuevo queda PENDIENTE ({@code twoFactorPendingSecret}) hasta que {@link #activate2FA} valide un código; el secreto vigente, los
     * métodos activos y {@code twoFactorEnabled} no se tocan, así un setup abandonado no apaga el 2FA.
     */
    public ResponseEntity<ResponseDTO> setup2FA(Map<String, String> body, HttpServletRequest request) {
        try {
            Usuario usuario = authSupport.usuarioFromRequest(request);
            var limitado = authSupport.limite2faUsuario(usuario.getId());
            if (limitado != null) return limitado;
            var porFallos = authSupport.bloqueoPorFallos(usuario.getId(), request);
            if (porFallos != null) return porFallos;
            boolean contrasenaOk = contrasenaVigente(usuario, body);
            if (usuario.hasTotpEnabled()) {
                // Rotar un secreto TOTP vigente exige además el código actual: la contraseña sola (o una sesión robada
                // con la contraseña) no alcanza para sustituir el segundo factor. Se evalúan SIEMPRE los dos y se
                // responde el mismo 401 que disable, sin revelar cuál de los dos falló.
                boolean codigoOk = codigoVigente(usuario, body);
                // El código se gasta solo con la contraseña correcta (una contraseña mala no lo quema): uno capturado
                // no sirve dos veces para rotar el secreto. Mismo 401 que cualquier otro rechazo.
                if (!contrasenaOk || !codigoOk || !gastarCodigo(usuario, body)) {
                    authSupport.registrarFalloCredencial(usuario.getId(), request);
                    return ResponseEntity.status(401).body(ResponseDTO.error(MSG_DISABLE_CREDENCIALES));
                }
            } else if (!contrasenaOk) {
                authSupport.registrarFalloCredencial(usuario.getId(), request);
                return ResponseEntity.status(401).body(ResponseDTO.error(MSG_CONTRASENA_REQUERIDA));
            }
            boolean pideCodigoCorreo = esPrimeraAppAdmin(usuario);
            if (pideCodigoCorreo && !enviarCodigoCorreo(usuario)) {
                return ResponseEntity.badRequest().body(ResponseDTO.error(AuthEmailOtpHandler.MENSAJE_ENVIO_FALLIDO));
            }
            String plainSecret  = twoFactorService.generateSecret();
            String encSecret    = twoFactorService.encryptForStorage(plainSecret);  // AES-256-GCM
            usuario.setTwoFactorPendingSecret(encSecret);   // pendiente: no reemplaza al vigente hasta activar
            usuarioService.guardar(usuario);
            String qrUri = twoFactorService.buildQrUri(usuario.getCorreo(), plainSecret);  // QR uses plaintext
            Map<String, Object> datos = new HashMap<>();
            datos.put("secret", plainSecret);  // return plaintext for manual entry
            datos.put("qrUri", qrUri);
            if (pideCodigoCorreo) datos.put("requiereCodigoCorreo", true);
            return ResponseEntity.ok(ResponseDTO.success(
                "Escanea el código QR con Google Authenticator y luego ingresá el código para activar", datos));
        } catch (SecurityException e) {
            return ResponseEntity.status(401).body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(ResponseDTO.error("Error al configurar 2FA"));
        }
    }

    private boolean codigoVigente(Usuario usuario, Map<String, String> body) {
        String code = body == null ? null : body.get("code");
        return code != null && !code.isBlank() && usuario.getTwoFactorSecret() != null
                && twoFactorService.verifyCode(usuario.getTwoFactorSecret(), code);
    }

    /** Gasta el código de la app ya validado: false si ese mismo código se usó en la ventana de reuso. */
    private boolean gastarCodigo(Usuario usuario, Map<String, String> body) {
        return twoFactorService.verifyCodeWithReplayProtection(usuario, body.get("code"));
    }

    private boolean contrasenaVigente(Usuario usuario, Map<String, String> body) {
        if (body == null) return false;
        String contrasena = body.get("contrasena");
        return contrasena != null && !contrasena.isBlank() && usuario.getContrasenaHash() != null
                && passwordEncoder.matches(contrasena, usuario.getContrasenaHash());
    }

    /** Secreto contra el que se valida el código de activación: el pendiente o, en setups previos al cambio, el sin activar. */
    private String secretoPorActivar(Usuario usuario) {
        if (usuario.getTwoFactorPendingSecret() != null) return usuario.getTwoFactorPendingSecret();
        // Setup iniciado antes de existir el secreto pendiente: el secreto quedó sin activar (TOTP no activo).
        return usuario.hasTotpEnabled() ? null : usuario.getTwoFactorSecret();
    }

    public ResponseEntity<ResponseDTO> activate2FA(Map<String, String> body, HttpServletRequest request) {
        String code = body == null ? null : body.get("code");
        if (code == null) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Código requerido"));
        }
        try {
            Usuario usuario = authSupport.usuarioFromRequest(request);
            var limitado = authSupport.limite2faUsuario(usuario.getId());
            if (limitado != null) return limitado;
            var porFallos = authSupport.bloqueoPorFallos(usuario.getId(), request);
            if (porFallos != null) return porFallos;
            if (!contrasenaVigente(usuario, body)) {
                authSupport.registrarFalloCredencial(usuario.getId(), request);
                return ResponseEntity.status(401).body(ResponseDTO.error(MSG_CONTRASENA_REQUERIDA));
            }
            String porActivar = secretoPorActivar(usuario);
            if (porActivar == null) {
                return ResponseEntity.badRequest().body(ResponseDTO.error("Primero iniciá la configuración 2FA"));
            }
            boolean primeraAppAdmin = esPrimeraAppAdmin(usuario);
            String codigoCorreo = body.get("codigoCorreo");
            if (primeraAppAdmin && (codigoCorreo == null || codigoCorreo.isBlank())) {
                return ResponseEntity.badRequest().body(ResponseDTO.error(MSG_CODIGO_CORREO_REQUERIDO));
            }
            if (!twoFactorService.verifyCode(porActivar, code)) {
                authSupport.registrarFalloCredencial(usuario.getId(), request);
                return ResponseEntity.status(400).body(ResponseDTO.error("Código incorrecto o expirado"));
            }
            // Después del código de la app: el del correo es de un solo uso y no se gasta por un error de tipeo en el otro.
            if (primeraAppAdmin) {
                var rechazo = rechazoCodigoCorreo(usuario, codigoCorreo, request);
                if (rechazo != null) return rechazo;
            }
            // Códigos de recuperación: al activar por primera vez y, en la primera app de un ADMIN, siempre (H6): si
            // conservaba unos viejos, quien enrola tiene que ver códigos que sirvan y los anteriores dejan de valer.
            boolean generaCodigos = primeraAppAdmin
                || usuario.getRecoveryCodes() == null || usuario.getRecoveryCodes().isBlank()
                || "[]".equals(usuario.getRecoveryCodes()); // lista agotada: el último código ya se gastó
            // Los códigos se generan antes (el hash es lento) para que el reclamo los guarde junto con el secreto.
            List<String> codigosNuevos = generaCodigos ? nuevosCodigosRecuperacion(usuario) : null;
            // Reclamo, guardado y corte de sesiones van en una sola transacción: si algo falla, no queda ni la app
            // ni códigos sin mostrar, el pendiente sigue y se puede reintentar.
            // Sin tanda nueva va null: la lista leída al inicio puede traer un código gastado desde entonces.
            String codigos = generaCodigos ? usuario.getRecoveryCodes() : null;
            if (!enTransaccion(() -> activarPendiente(usuario, code, porActivar, codigos, primeraAppAdmin))) {
                return ResponseEntity.status(409).body(ResponseDTO.error("Código incorrecto o expirado"));
            }
            Map<String, Object> datos = new HashMap<>();
            datos.put("methods", usuario.getActiveMethods());
            if (generaCodigos) datos.put("recoveryCodes", codigosNuevos);
            if (primeraAppAdmin) cerrarEnrolamientoAdmin(usuario, request, datos);
            return ResponseEntity.ok(ResponseDTO.success(generaCodigos
                ? "Autenticación de dos factores (App) activada correctamente"
                : "App de autenticación añadida correctamente", datos));
        } catch (SecurityException e) {
            return ResponseEntity.status(401).body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(ResponseDTO.error("Error al activar 2FA"));
        }
    }

    /**
     * Activa la app sobre la cuenta y la persiste. De varias activaciones simultáneas del mismo pendiente, solo la
     * que cambia la fila sigue: false para las demás.
     */
    private boolean activarPendiente(Usuario usuario, String code, String porActivar, String codigos,
                                     boolean primeraAppAdmin) {
        boolean conPendiente = usuario.getTwoFactorPendingSecret() != null;
        if (conPendiente && !twoFactorService.reclamarTotpPendiente(usuario, code, codigos)) return false;
        // Camino legado (setup anterior a existir el secreto pendiente): la activación va en memoria y se guarda.
        // Con pendiente, el reclamo ya guardó todo: la copia en memoria no se vuelve a escribir sobre la fila.
        usuario.setTwoFactorSecret(porActivar);
        usuario.setTwoFactorPendingSecret(null);
        // El código de activación queda como usado: no se puede reutilizar en la ventana de reuso.
        usuario.setTotpLastUsedOtp(code.replaceAll("\\s+", ""));
        usuario.setTotpLastUsedAt(LocalDateTime.now(Constants.ZONA_CR));
        usuario.addMethod(Constants.METODO_2FA_TOTP);
        if (primeraAppAdmin) sesionesUsuarioService.cortarSesiones(usuario);
        else if (!conPendiente) usuarioService.guardar(usuario);
        return true;
    }

    /** Sin gestor de transacciones (tests unitarios) corre directo. */
    private boolean enTransaccion(BooleanSupplier accion) {
        if (txManager == null) return accion.getAsBoolean();
        return Boolean.TRUE.equals(new TransactionTemplate(txManager).execute(st -> accion.getAsBoolean()));
    }

    public ResponseEntity<ResponseDTO> disable2FA(Map<String, String> body, HttpServletRequest request) {
        String contrasena = body == null ? null : body.get("contrasena");
        String code       = body == null ? null : body.get("code");

        if (contrasena == null || contrasena.isBlank() || code == null || code.isBlank()) {
            return ResponseEntity.status(401).body(ResponseDTO.error(MSG_DISABLE_CREDENCIALES));
        }
        try {
            Usuario usuario = authSupport.usuarioFromRequest(request);
            var limitado = authSupport.limite2faUsuario(usuario.getId());
            if (limitado != null) return limitado;
            var porFallos = authSupport.bloqueoPorFallos(usuario.getId(), request);
            if (porFallos != null) return porFallos;
            if (usuario.getTwoFactorSecret() == null) {
                return ResponseEntity.badRequest().body(ResponseDTO.error("La app de autenticación no está activa"));
            }
            // Se evalúan los dos factores siempre y se responde igual: sin oráculo de cuál falló.
            boolean contrasenaOk = usuario.getContrasenaHash() != null
                    && passwordEncoder.matches(contrasena, usuario.getContrasenaHash());
            boolean codigoOk = twoFactorService.verifyCode(usuario.getTwoFactorSecret(), code);
            if (!contrasenaOk || !codigoOk) {
                authSupport.registrarFalloCredencial(usuario.getId(), request);
                return ResponseEntity.status(401).body(ResponseDTO.error(MSG_DISABLE_CREDENCIALES));
            }
            // Con la política ADMIN encendida no se puede quitar el único factor fuerte. Va después de validar las
            // credenciales: sin ellas no se revela nada de la cuenta.
            if (cuentaParaPolitica(usuario).filter(adminDosPasosPolicy::impideQuitarApp).isPresent()) {
                return ResponseEntity.status(409).body(ResponseDTO.error(MSG_APP_OBLIGATORIA));
            }
            // El código se gasta recién aquí, con las dos credenciales ya válidas: uno capturado no sirve dos veces
            // para desactivar. Mismo 401 que cualquier otro rechazo.
            if (!gastarCodigo(usuario, body)) {
                authSupport.registrarFalloCredencial(usuario.getId(), request);
                return ResponseEntity.status(401).body(ResponseDTO.error(MSG_DISABLE_CREDENCIALES));
            }
            // Remove TOTP from methods; leave EMAIL_OTP if it exists
            usuario.removeMethod(Constants.METODO_2FA_TOTP);
            usuario.setTwoFactorSecret(null);
            usuario.setTwoFactorPendingSecret(null);
            // Clear replay protection fields
            usuario.setTotpLastUsedOtp(null);
            usuario.setTotpLastUsedAt(null);
            // Only clear recovery codes if ALL 2FA is disabled
            if (!Boolean.TRUE.equals(usuario.getTwoFactorEnabled())) {
                usuario.setRecoveryCodes(null);
            }
            usuarioService.guardar(usuario);
            return ResponseEntity.ok(ResponseDTO.success("App de autenticación desactivada correctamente",
                Map.of("methods", usuario.getActiveMethods())));
        } catch (SecurityException e) {
            return ResponseEntity.status(401).body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(ResponseDTO.error("Error al desactivar 2FA"));
        }
    }

    public ResponseEntity<ResponseDTO> status2FA(HttpServletRequest request) {
        try {
            Usuario usuario = authSupport.usuarioFromRequest(request);
            boolean enabled = Boolean.TRUE.equals(usuario.getTwoFactorEnabled());
            Map<String, Object> datos = new HashMap<>();
            datos.put("enabled",         enabled);
            datos.put("methods",         usuario.getActiveMethods());
            datos.put("totpEnabled",     usuario.hasTotpEnabled());
            datos.put("emailOtpEnabled", usuario.hasEmailOtpEnabled());
            // Solo durante la gracia y para un ADMIN sin factor fuerte: último día (AAAA-MM-DD) y días que faltan.
            cuentaParaPolitica(usuario).flatMap(adminDosPasosPolicy::avisoDeGracia).ifPresent(hasta -> {
                datos.put("adminObligatorioHasta", hasta.toString());
                datos.put("adminObligatorioDias", ChronoUnit.DAYS.between(LocalDate.now(Constants.ZONA_CR), hasta));
            });
            return ResponseEntity.ok(ResponseDTO.success("OK", datos));
        } catch (SecurityException e) {
            return ResponseEntity.status(401).body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(ResponseDTO.error("Error al consultar estado 2FA"));
        }
    }
}
