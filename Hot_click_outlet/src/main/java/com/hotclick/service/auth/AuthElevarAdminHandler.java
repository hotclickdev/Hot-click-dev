package com.hotclick.service.auth;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Usuario;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.OtpService;
import com.hotclick.service.ResendEmailService;
import com.hotclick.service.email.EmailLayoutHelper;
import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.SesionesUsuarioService;
import com.hotclick.service.TwoFactorService;
import com.hotclick.service.UsuarioService;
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

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

/**
 * "Entrar como administrador" desde la sesión de comprador. Una cuenta ADMIN o staff que entró con Google (sin
 * contraseña) recibe solo sesión de comprador; acá sube a sesión ADMIN completa únicamente si supera un segundo
 * factor de app (TOTP: Google Authenticator, Microsoft Authenticator u otra estándar).
 *
 * Reglas comunes a todos los pasos: el JWT debe ser la sesión de comprador de esa misma cuenta (nunca una sesión
 * ADMIN ya completa, ni de soporte, ni temporal), la cuenta debe estar activa y ser ADMIN/staff, y se aplican el
 * límite por usuario+IP y el bloqueo por fallos del 2FA de login. Las respuestas de rechazo son genéricas.
 *
 * Primer enrolamiento (sin TOTP): el secreto solo se genera tras canjear un código fresco enviado al correo de la
 * cuenta, para que un token de sesión robado no baste para armar un segundo factor propio.
 */
@Service
public class AuthElevarAdminHandler {

    private static final Logger log = LoggerFactory.getLogger(AuthElevarAdminHandler.class);

    static final String MSG_NO_DISPONIBLE = "Esta opción no está disponible para tu sesión.";
    static final String MSG_CODIGO = "Código incorrecto o expirado";
    static final String MSG_TOTP_YA = "Esta cuenta ya tiene verificación en dos pasos.";
    static final String MSG_PASSKEY =
        "Tu cuenta ya tiene una llave de seguridad. Para administrar, cerrá sesión y entrá con tu contraseña y esa llave.";
    static final String MSG_CODIGO_CORREO_REQUERIDO = "Escribí también el código que te enviamos al correo.";
    /** Marca para la pantalla: hay que volver a pedir y escribir el código del correo. */
    static final Map<String, Object> DATOS_PIDE_CORREO = Map.of("requiereCodigoCorreo", true);
    static final String METODO_AUDITORIA_TOTP = "ELEVAR_TOTP";
    static final String METODO_AUDITORIA_CORREO = "ELEVAR_CORREO";
    static final String METODO_AUDITORIA_RECUPERACION = "ELEVAR_RECUPERACION";

    @Autowired private UsuarioService       usuarioService;
    @Autowired private JwtUtil              jwtUtil;
    @Autowired private TwoFactorService     twoFactorService;
    @Autowired private PasswordEncoder      passwordEncoder;
    @Autowired private OtpService           otpService;
    @Autowired private SecurityAuditService securityAuditService;
    @Autowired private AuthSupport          authSupport;
    @Autowired private ResendEmailService   resendEmailService;
    @Autowired private EmailLayoutHelper    layout;
    @Autowired private AdminDosPasosPolicy  adminDosPasosPolicy;
    @Autowired private SesionesUsuarioService sesionesUsuarioService;
    @Autowired(required = false) private PlatformTransactionManager txManager;

    /**
     * true si la cuenta ya tiene un 2FA que impide enrolar una app desde acá. Con la política ADMIN encendida, el
     * código por correo no lo impide (no cuenta como factor fuerte y la app se agrega encima, el correo se conserva) y
     * una passkey sí, aunque la cuenta no tenga {@code twoFactorEnabled} (R1).
     */
    private boolean yaTieneDosPasos(Usuario usuario) {
        if (adminDosPasosPolicy.passkeyImpideEnrolarApp(usuario)) return true;
        return Boolean.TRUE.equals(usuario.getTwoFactorEnabled())
            && !adminDosPasosPolicy.puedeEnrolarAppSobreCorreo(usuario);
    }

    /** 409 de quien ya tiene segundo factor. Con passkey dice cómo entrar: esta pantalla no la pide. */
    private ResponseEntity<ResponseDTO> rechazoYaTieneDosPasos(Usuario usuario) {
        String mensaje = adminDosPasosPolicy.passkeyImpideEnrolarApp(usuario) ? MSG_PASSKEY : MSG_TOTP_YA;
        return ResponseEntity.status(409).body(ResponseDTO.error(mensaje));
    }

    /** Resultado de validar la sesión: o el usuario elegible, o la respuesta de rechazo ya armada. */
    private record Contexto(Usuario usuario, ResponseEntity<ResponseDTO> rechazo) {}

    private Contexto validar(HttpServletRequest request) {
        String auth = request.getHeader("Authorization");
        if (auth == null || !auth.startsWith("Bearer ")) {
            return rechazo(401, "Token de autenticación requerido");
        }
        String jwt = auth.substring(7);
        try {
            // Solo la sesión de comprador de una cuenta elevada: cualquier otro token (admin ya completo, soporte,
            // temporal, de negocio) se rechaza igual, sin decir por qué.
            if (!jwtUtil.isSesionCompradorToken(jwt)) {
                return rechazo(403, MSG_NO_DISPONIBLE);
            }
            Long userId = jwtUtil.extractUserId(jwt);
            Optional<Usuario> opt = usuarioService.buscarPorIdConRoles(userId);
            if (opt.isEmpty()) {
                return rechazo(401, "Credenciales inválidas");
            }
            Usuario usuario = opt.get();
            if (!AuthSupport.estaActiva(usuario)) {
                return rechazo(401, CuentaNoActivaException.MENSAJE);
            }
            if (!ClerkSyncService.ELEVADA_ADMIN.equals(ClerkSyncService.cuentaElevada(usuario))) {
                return rechazo(403, MSG_NO_DISPONIBLE);
            }
            if (usuario.getBloqueadoHasta() != null
                    && LocalDateTime.now(Constants.ZONA_CR).isBefore(usuario.getBloqueadoHasta())) {
                return rechazo(403, "Cuenta temporalmente bloqueada. Intentá más tarde.");
            }
            var limitado = authSupport.limite2faLoginUsuario(usuario.getId(), request);
            if (limitado != null) return new Contexto(null, limitado);
            var porFallos = authSupport.bloqueoPorFallos(usuario.getId(), request);
            if (porFallos != null) return new Contexto(null, porFallos);
            return new Contexto(usuario, null);
        } catch (RuntimeException e) {
            // Solo la clase: nunca mensajes ni datos de la cuenta (un 401 mudo escondio un LazyInitializationException).
            log.warn("[elevar] validación fallida: {}", e.getClass().getSimpleName());
            return rechazo(401, "Token expirado o inválido");
        }
    }

    private static Contexto rechazo(int status, String mensaje) {
        return new Contexto(null, ResponseEntity.status(status).body(ResponseDTO.error(mensaje)));
    }

    /** Paso 1: dice si hay que pedir el código de la app o configurarla primero. No entrega ningún secreto. */
    public ResponseEntity<ResponseDTO> iniciar(HttpServletRequest request) {
        Contexto ctx = validar(request);
        if (ctx.rechazo() != null) return ctx.rechazo();
        if (ctx.usuario().hasTotpEnabled()) {
            return ResponseEntity.ok(ResponseDTO.success("OK", Map.of("requires2fa", true, "method", Constants.METODO_2FA_TOTP)));
        }
        if (yaTieneDosPasos(ctx.usuario())) {
            // 2FA por otro método (p. ej. correo): esta ruta no enrola una app encima de otro factor.
            return rechazoYaTieneDosPasos(ctx.usuario());
        }
        return ResponseEntity.ok(ResponseDTO.success("OK", Map.of("requiereConfigurar", true)));
    }

    /** Paso 2 (con app ya configurada): código de la app (o de recuperación) a cambio de la sesión ADMIN. */
    public ResponseEntity<?> verificar(Map<String, String> body, HttpServletRequest request) {
        Contexto ctx = validar(request);
        if (ctx.rechazo() != null) return ctx.rechazo();
        Usuario usuario = ctx.usuario();
        String code = valor(body, "code");
        String recoveryCode = valor(body, "recoveryCode");
        if (code == null && recoveryCode == null) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Datos incompletos"));
        }
        if (!usuario.hasTotpEnabled()) {
            return ResponseEntity.status(400).body(ResponseDTO.error("Primero configurá la app de autenticación."));
        }
        try {
            if (recoveryCode != null) {
                String normalizado = twoFactorService.normalizeRecoveryCode(recoveryCode);
                List<String> guardados = new ArrayList<>(twoFactorService.jsonToCodes(usuario.getRecoveryCodes()));
                int idx = -1;
                for (int i = 0; i < guardados.size(); i++) {
                    if (passwordEncoder.matches(normalizado, guardados.get(i))) { idx = i; break; }
                }
                // Se gasta con un solo UPDATE condicional: con dos peticiones simultáneas con el mismo código, la que
                // no cambia la fila recibe el mismo rechazo que un código inválido.
                if (idx >= 0) guardados.remove(idx);
                if (idx < 0 || !twoFactorService.consumeRecoveryCode(usuario, guardados)) {
                    return fallo(usuario, request, METODO_AUDITORIA_RECUPERACION);
                }
                return exito(usuario, request, METODO_AUDITORIA_RECUPERACION);
            }
            if (!twoFactorService.verifyCodeWithReplayProtection(usuario, code)) {
                return fallo(usuario, request, METODO_AUDITORIA_TOTP);
            }
            return exito(usuario, request, METODO_AUDITORIA_TOTP);
        } catch (RuntimeException e) {
            log.error("[ElevarAdmin] verificar error: {}", e.getClass().getSimpleName());
            return ResponseEntity.status(401).body(ResponseDTO.error(MSG_CODIGO));
        }
    }

    /** Primer enrolamiento, paso A: envía un código al correo de la cuenta. */
    public ResponseEntity<ResponseDTO> enviarCodigoCorreo(HttpServletRequest request) {
        Contexto ctx = validar(request);
        if (ctx.rechazo() != null) return ctx.rechazo();
        Usuario usuario = ctx.usuario();
        if (yaTieneDosPasos(usuario)) {
            return rechazoYaTieneDosPasos(usuario);
        }
        try {
            // Se reutiliza el tipo 2FA_LOGIN (5 min): evita una migración solo por un tipo de OTP nuevo.
            otpService.enviarOtp(usuario, Constants.OTP_TIPO_2FA_LOGIN);
            AuthAuditSupport.run(log, () -> securityAuditService.logOtpSent(usuario.getId(), usuario.getCorreo(), "/api/auth/elevar/codigo-correo"));
            return ResponseEntity.ok(ResponseDTO.success("Te enviamos un código a tu correo.", null));
        } catch (RuntimeException e) {
            log.warn("[ElevarAdmin] envío de código falló: {}", e.getClass().getSimpleName());
            return ResponseEntity.badRequest().body(ResponseDTO.error(AuthEmailOtpHandler.MENSAJE_ENVIO_FALLIDO));
        }
    }

    /** Primer enrolamiento, paso B: canjea el código del correo y deja un secreto TOTP PENDIENTE. */
    public ResponseEntity<ResponseDTO> setupTotp(Map<String, String> body, HttpServletRequest request) {
        Contexto ctx = validar(request);
        if (ctx.rechazo() != null) return ctx.rechazo();
        Usuario usuario = ctx.usuario();
        if (yaTieneDosPasos(usuario)) {
            return rechazoYaTieneDosPasos(usuario);
        }
        String codigoCorreo = valor(body, "codigoCorreo");
        if (codigoCorreo == null) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Código requerido"));
        }
        try {
            var otp = otpService.verificarOtp(usuario, Constants.OTP_TIPO_2FA_LOGIN, codigoCorreo);
            // Con la política ADMIN encendida el código se gasta recién al activar la app (A1): aquí solo se verifica.
            if (!adminDosPasosPolicy.exigeCodigoCorreoAlEnrolar(usuario)) otpService.marcarUsado(otp);
        } catch (RuntimeException e) {
            authSupport.registrarFalloCredencial(usuario.getId(), request);
            AuthAuditSupport.run(log, () -> securityAuditService.log2FAFailed(usuario.getId(), usuario.getCorreo(), request, METODO_AUDITORIA_CORREO));
            return ResponseEntity.status(401).body(ResponseDTO.error(MSG_CODIGO));
        }
        try {
            String plano = twoFactorService.generateSecret();
            usuario.setTwoFactorPendingSecret(twoFactorService.encryptForStorage(plano));
            usuarioService.guardar(usuario);
            String qrUri = twoFactorService.buildQrUri(usuario.getCorreo(), plano);
            return ResponseEntity.ok(ResponseDTO.success(
                "Escaneá el código QR con Google Authenticator o Microsoft Authenticator y escribí el código que te muestre",
                Map.of("secret", plano, "qrUri", qrUri)));
        } catch (RuntimeException e) {
            log.error("[ElevarAdmin] setup error: {}", e.getClass().getSimpleName());
            return ResponseEntity.status(500).body(ResponseDTO.error("Error al configurar 2FA"));
        }
    }

    /** Primer enrolamiento, paso C: valida el código de la app, activa TOTP y entrega la sesión ADMIN. */
    public ResponseEntity<ResponseDTO> activarTotp(Map<String, String> body, HttpServletRequest request) {
        Contexto ctx = validar(request);
        if (ctx.rechazo() != null) return ctx.rechazo();
        Usuario usuario = ctx.usuario();
        if (yaTieneDosPasos(usuario)) {
            return rechazoYaTieneDosPasos(usuario);
        }
        String codeCrudo = valor(body, "code");
        if (codeCrudo == null) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Código requerido"));
        }
        // Sin espacios: es lo que se guarda como «usado» y lo que /elevar/verificar compara contra él.
        String code = codeCrudo.replaceAll("\\s+", "");
        String pendiente = usuario.getTwoFactorPendingSecret();
        if (pendiente == null) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Primero iniciá la configuración."));
        }
        // A1: con la política encendida ningún secreto pendiente se activa sin el código del correo, venga de donde venga.
        boolean exigeCorreo = adminDosPasosPolicy.exigeCodigoCorreoAlEnrolar(usuario);
        String codigoCorreo = valor(body, "codigoCorreo");
        if (exigeCorreo && codigoCorreo == null) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(MSG_CODIGO_CORREO_REQUERIDO, DATOS_PIDE_CORREO));
        }
        try {
            if (!twoFactorService.verifyCode(pendiente, code)) {
                authSupport.registrarFalloCredencial(usuario.getId(), request);
                AuthAuditSupport.run(log, () -> securityAuditService.log2FAFailed(usuario.getId(), usuario.getCorreo(), request, METODO_AUDITORIA_TOTP));
                return ResponseEntity.status(401).body(ResponseDTO.error(MSG_CODIGO));
            }
            // Después del código de la app: el del correo es de un solo uso y no se gasta por un error de tipeo en el otro.
            if (exigeCorreo) {
                try {
                    otpService.marcarUsado(otpService.verificarOtp(usuario, Constants.OTP_TIPO_2FA_LOGIN, codigoCorreo));
                } catch (RuntimeException e) {
                    authSupport.registrarFalloCredencial(usuario.getId(), request);
                    AuthAuditSupport.run(log, () -> securityAuditService.log2FAFailed(usuario.getId(), usuario.getCorreo(), request, METODO_AUDITORIA_CORREO));
                    return ResponseEntity.status(401).body(ResponseDTO.error(MSG_CODIGO, DATOS_PIDE_CORREO));
                }
            }
            // Se muestran una sola vez: se regeneran siempre acá, porque quien enrola la app tiene que verlos.
            // Se generan antes del reclamo (el hash es lento) para que este los guarde junto con el secreto.
            List<String> planos = twoFactorService.generateRecoveryCodes();
            List<String> hashes = planos.stream()
                .map(c -> passwordEncoder.encode(twoFactorService.normalizeRecoveryCode(c)))
                .collect(Collectors.toList());
            String codigos = twoFactorService.codesToJson(hashes);
            // Reclamo, guardado y corte de sesiones van en una sola transacción: si algo falla, no queda ni la app
            // ni códigos sin mostrar, el pendiente sigue y se puede reintentar.
            if (!enTransaccion(() -> activarPendiente(usuario, code, codigos))) {
                authSupport.registrarFalloCredencial(usuario.getId(), request);
                AuthAuditSupport.run(log, () -> securityAuditService.log2FAFailed(usuario.getId(), usuario.getCorreo(), request, METODO_AUDITORIA_TOTP));
                return ResponseEntity.status(409).body(ResponseDTO.error(MSG_CODIGO));
            }
            avisarPorCorreo(usuario, "Activaste una app de autenticación",
                "Se activó una app de autenticación (TOTP) en tu cuenta de administración.");
            Map<String, Object> datos = new HashMap<>();
            datos.put("recoveryCodes", planos);
            agregarSesionNueva(usuario, request, datos);
            return ResponseEntity.ok(ResponseDTO.success("App de autenticación activada", datos));
        } catch (RuntimeException e) {
            log.error("[ElevarAdmin] activar error: {}", e.getClass().getSimpleName());
            return ResponseEntity.status(500).body(ResponseDTO.error("Error al activar 2FA"));
        }
    }

    /**
     * Reclama el pendiente y persiste la cuenta. De varias activaciones simultáneas del mismo pendiente, solo la que
     * cambia la fila sigue: false para las demás.
     */
    private boolean activarPendiente(Usuario usuario, String code, String codigos) {
        if (!twoFactorService.reclamarTotpPendiente(usuario, code, codigos)) return false;
        // Antes de emitir la sesión nueva: las abiertas antes de enrolar nacieron sin este factor y no deben seguir.
        if (adminDosPasosPolicy.cortaSesionesAlEnrolar(usuario)) sesionesUsuarioService.cortarSesiones(usuario);
        else usuarioService.guardar(usuario);
        return true;
    }

    /** Sin gestor de transacciones (tests unitarios) corre directo. */
    private boolean enTransaccion(BooleanSupplier accion) {
        if (txManager == null) return accion.getAsBoolean();
        return Boolean.TRUE.equals(new TransactionTemplate(txManager).execute(st -> accion.getAsBoolean()));
    }

    /**
     * H6: la app ya quedó activa. Si falla la emisión de la sesión, se responde igual con los códigos de recuperación,
     * que no se pueden volver a mostrar, y sin {@code auth}: la persona vuelve a entrar. Apagada, el fallo sigue su curso.
     */
    private void agregarSesionNueva(Usuario usuario, HttpServletRequest request, Map<String, Object> datos) {
        try {
            datos.put("auth", exito(usuario, request, METODO_AUDITORIA_TOTP).getBody());
        } catch (RuntimeException e) {
            if (!adminDosPasosPolicy.encendida()) throw e;
            log.error("[ElevarAdmin] app activada sin sesión nueva userId={}: {}", usuario.getId(), e.getClass().getSimpleName());
        }
    }

    private ResponseEntity<?> fallo(Usuario usuario, HttpServletRequest request, String metodo) {
        authSupport.registrarFalloCredencial(usuario.getId(), request);
        log.warn("[ElevarAdmin] segundo factor incorrecto userId={} metodo={}", usuario.getId(), metodo);
        AuthAuditSupport.run(log, () -> securityAuditService.log2FAFailed(usuario.getId(), usuario.getCorreo(), request, metodo));
        return ResponseEntity.status(401).body(ResponseDTO.error(MSG_CODIGO));
    }

    private ResponseEntity<com.hotclick.dto.AuthResponse> exito(Usuario usuario, HttpServletRequest request, String metodo) {
        usuarioService.resetearIntentosFallidos(usuario.getId(), authSupport.ipCliente(request));
        log.info("[ElevarAdmin] elevación a ADMIN exitosa userId={} metodo={}", usuario.getId(), metodo);
        AuthAuditSupport.run(log, () -> securityAuditService.log2FASuccess(usuario.getId(), usuario.getCorreo(), request, metodo));
        AuthAuditSupport.run(log, () -> securityAuditService.logAdminAction(
            usuario.getId(), usuario.getCorreo(), "ELEVAR_A_ADMIN_2FA", "Usuario", usuario.getId()));
        var respuesta = ResponseEntity.ok(authSupport.buildAuthResponse(usuario));
        avisarPorCorreo(usuario, "Entraste como administrador",
            "Se entró como administrador a tu cuenta desde la sesión de comprador.");
        return respuesta;
    }

    private void avisarPorCorreo(Usuario usuario, String titulo, String detalle) {
        AvisoSeguridadCorreo.enviar(resendEmailService, layout, log, usuario, titulo, detalle);
    }

    private static String valor(Map<String, String> body, String clave) {
        if (body == null) return null;
        String v = body.get(clave);
        return v == null || v.isBlank() ? null : v.trim();
    }
}
