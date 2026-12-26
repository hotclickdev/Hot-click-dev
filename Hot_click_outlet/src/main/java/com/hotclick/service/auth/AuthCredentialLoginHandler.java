package com.hotclick.service.auth;

import com.hotclick.dto.JwtRequest;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.SecurityDetectionService;
import com.hotclick.service.TurnstileService;
import com.hotclick.service.UsuarioService;
import com.hotclick.service.WebAuthnService;
import com.hotclick.utils.Constants;
import com.hotclick.utils.EmpresaNombre;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import com.hotclick.controller.crm.CrmClienteMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class AuthCredentialLoginHandler {

    private static final Logger log = LoggerFactory.getLogger(AuthCredentialLoginHandler.class);
    private static final String MSG_CREDENCIALES = "Credenciales inválidas";
    private static final String KEY_SUCCESS = "success";
    private static final String KEY_TEMP_TOKEN = "tempToken";
    private static final String KEY_MESSAGE = "message";
    /**
     * Bcrypt cost 12 generado al cargar la clase (no es una credencial).
     * Solo iguala el timing de {@code matches} cuando el correo no existe.
     */
    private static final String HASH_TIMING_DESCONOCIDO =
        new BCryptPasswordEncoder(12).encode("timing-pad");

    @Autowired private UsuarioService              usuarioService;
    @Autowired private JwtUtil                     jwtUtil;
    @Autowired private PasswordEncoder             passwordEncoder;
    @Autowired private WebAuthnService             webAuthnService;
    @Autowired private MiembroEmpresaRepository    miembroEmpresaRepository;
    @Autowired private SecurityAuditService        securityAuditService;
    @Autowired private SecurityDetectionService    securityDetectionService;
    @Autowired private TurnstileService            turnstileService;
    @Autowired private AuthSupport                 authSupport;
    @Autowired private AdminDosPasosPolicy         adminDosPasosPolicy;

    public ResponseEntity<?> login(JwtRequest request, HttpServletRequest httpRequest) {
        if (!turnstileService.verify(request.getTurnstileToken(), securityAuditService.getIp(httpRequest))) {
            return ResponseEntity.status(400).body(ResponseDTO.error("Verificación anti-bot fallida. Intentá de nuevo."));
        }
        request.setCorreo(com.hotclick.utils.CorreoNormalizer.normalizar(request.getCorreo())); // A1: igual que el registro
        Optional<Usuario> usuarioOpt = usuarioService.buscarPorCorreo(request.getCorreo());
        if (usuarioOpt.isEmpty()) {
            return rechazarUsuarioDesconocido(request, httpRequest);
        }

        Usuario usuario = usuarioOpt.get();
        ResponseEntity<?> bloqueo = rechazarSiBloqueado(usuario, request, httpRequest);
        if (bloqueo != null) return bloqueo;
        ResponseEntity<?> ipAgotada = rechazarSiIpAgotada(usuario, request, httpRequest);
        if (ipAgotada != null) return ipAgotada;
        ResponseEntity<?> clave = rechazarSiClaveIncorrecta(usuario, request, httpRequest);
        if (clave != null) return clave;
        ResponseEntity<?> estado = rechazarSiEstadoInvalido(usuario);
        if (estado != null) return estado;

        // La contraseña correcta NO limpia los contadores de fallos: con 2FA/WebAuthn la autenticación aún no terminó
        // y quien solo tiene la contraseña no debe poder borrar el tope global. Se limpian al completar el login
        // (sin 2FA, abajo; con 2FA, en AuthTotpVerifyHandler tras verificar el código).
        usuarioService.actualizarUltimoAcceso(usuario.getId());
        // Con el código por correo activo (que no alcanza para ADMIN) primero se pide ese código, como siempre: la
        // contraseña sola no da ninguna sesión. AuthTotpVerifyHandler aplica la política después de verificarlo.
        if (!Boolean.TRUE.equals(usuario.getTwoFactorEnabled()) && adminDosPasosPolicy.exigeSegundoFactor(usuario)) {
            // 2FA obligatorio para ADMIN (interruptor apagado por defecto): sin segundo factor no hay sesión ADMIN.
            // Sesión de comprador + «Entrar como administrador», que enrola la app. Se audita como degradado, no como
            // login exitoso de ADMIN, y los fallos previos no se limpian: la autenticación ADMIN no terminó.
            log.info("[admin-2fa] ADMIN sin segundo factor recibe sesión de comprador userId={}", usuario.getId());
            AuthAuditSupport.run(log, () -> securityAuditService.logLoginDegradadoAdminSin2fa(usuario.getId(), usuario.getCorreo(), httpRequest));
            return ResponseEntity.ok(authSupport.buildAuthResponseAdminSin2fa(usuario));
        }
        AuthAuditSupport.run(log, () -> securityAuditService.logLoginSuccess(usuario.getId(), usuario.getCorreo(), httpRequest));

        boolean esAdminIT = usuario.getRoles().stream()
            .anyMatch(r -> Constants.ROL_ADMIN.equals(r.getNombreRol()));
        if (esAdminIT && webAuthnService.tieneCredenciales(usuario.getCorreo())) {
            return respuestaWebauthn(usuario);
        }
        if (Boolean.TRUE.equals(usuario.getTwoFactorEnabled())) {
            return respuesta2fa(usuario);
        }
        // Sin 2FA, la autenticación terminó acá: los tropiezos previos ya no cuentan.
        usuarioService.resetearIntentosFallidos(usuario.getId(), authSupport.ipCliente(httpRequest));
        ResponseEntity<?> multi = respuestaMultiEmpresa(usuario);
        if (multi != null) return multi;
        return ResponseEntity.ok(authSupport.buildAuthResponse(usuario));
    }

    private ResponseEntity<?> rechazarUsuarioDesconocido(JwtRequest request, HttpServletRequest httpRequest) {
        passwordEncoder.matches(request.getContrasena(), HASH_TIMING_DESCONOCIDO);
        AuthAuditSupport.run(log, () -> securityAuditService.logLoginFailed(request.getCorreo(), httpRequest, "user_not_found"));
        AuthAuditSupport.run(log, () -> securityDetectionService.recordFailedLogin(securityAuditService.getIp(httpRequest), request.getCorreo()));
        return respuestaCredencialesInvalidas();
    }

    private ResponseEntity<?> rechazarSiBloqueado(Usuario usuario, JwtRequest request, HttpServletRequest httpRequest) {
        if (usuario.getBloqueadoHasta() == null || !LocalDateTime.now(Constants.ZONA_CR).isBefore(usuario.getBloqueadoHasta())) {
            return null;
        }
        log.warn("Login bloqueado para {}: cuenta bloqueada hasta {}", CrmClienteMapper.enmascararCorreo(request.getCorreo()), usuario.getBloqueadoHasta());
        AuthAuditSupport.run(log, () -> securityAuditService.logLoginBlocked(request.getCorreo(), httpRequest));
        return ResponseEntity.status(403).body(ResponseDTO.error(
            "Cuenta temporalmente bloqueada por múltiples intentos fallidos. Revisá tu correo para recuperar el acceso."));
    }

    /**
     * Esta IP ya falló {@code ip-max} veces contra este usuario: se rechaza igual que una contraseña mala (mismo
     * 401, mismo costo de hash) para que el bloqueo no sirva para saber que el correo existe. Solo afecta a esa IP.
     */
    private ResponseEntity<?> rechazarSiIpAgotada(Usuario usuario, JwtRequest request, HttpServletRequest httpRequest) {
        if (!usuarioService.ipBloqueadaParaUsuario(usuario.getId(), authSupport.ipCliente(httpRequest))) return null;
        passwordEncoder.matches(request.getContrasena(), HASH_TIMING_DESCONOCIDO);
        AuthAuditSupport.run(log, () -> securityAuditService.logLoginBlocked(request.getCorreo(), httpRequest));
        return respuestaCredencialesInvalidas();
    }

    private ResponseEntity<?> rechazarSiClaveIncorrecta(Usuario usuario, JwtRequest request, HttpServletRequest httpRequest) {
        if (passwordEncoder.matches(request.getContrasena(), usuario.getContrasenaHash())) return null;
        authSupport.registrarFalloCredencial(usuario.getId(), httpRequest);
        AuthAuditSupport.run(log, () -> securityAuditService.logLoginFailed(request.getCorreo(), httpRequest, "wrong_password"));
        AuthAuditSupport.run(log, () -> securityDetectionService.recordFailedLogin(securityAuditService.getIp(httpRequest), request.getCorreo()));
        return respuestaCredencialesInvalidas();
    }

    private ResponseEntity<?> rechazarSiEstadoInvalido(Usuario usuario) {
        int estado = usuario.getEstado() == null ? 0 : usuario.getEstado();
        if (estado == Constants.ESTADO_PENDIENTE) {
            // QA4-004: el login ya no manda código. Solo se envía cuando la persona lo pide
            // (POST /api/auth/reenviar-verificacion); antes cada login gastaba un código del tope.
            return respuestaCuentaBloqueada("Verificá tu correo para activar la cuenta.");
        }
        if (estado == Constants.ESTADO_INACTIVO
                || estado == Constants.ESTADO_SUSPENDIDO
                || estado == Constants.ESTADO_ELIMINADO) {
            // BAJO área 2: mismo 401 genérico que clave mala (un 403 revelaba que la cuenta existe).
            return respuestaCredencialesInvalidas();
        }
        // Cualquier otro valor (p. ej. sin estado) tampoco entra: solo el estado 1 recibe tokens.
        return estado == Constants.ESTADO_ACTIVO ? null : respuestaCredencialesInvalidas();
    }

    private static ResponseEntity<?> respuestaCredencialesInvalidas() {
        return ResponseEntity.status(401).body(ResponseDTO.error(MSG_CREDENCIALES));
    }

    private static ResponseEntity<?> respuestaCuentaBloqueada(String mensaje) {
        return ResponseEntity.status(403).body(ResponseDTO.error(mensaje));
    }

    private ResponseEntity<?> respuestaWebauthn(Usuario usuario) {
        String tempToken = jwtUtil.generateTempToken(usuario.getCorreo(), usuario.getId());
        return ResponseEntity.ok(Map.of(
            KEY_SUCCESS, true,
            "requiresWebauthn", true,
            KEY_TEMP_TOKEN, tempToken,
            KEY_MESSAGE, "Usá tu llave de seguridad para completar el inicio de sesión."
        ));
    }

    private ResponseEntity<?> respuesta2fa(Usuario usuario) {
        String tempToken = jwtUtil.generateTempToken(usuario.getCorreo(), usuario.getId());
        List<String> methods = usuario.getActiveMethods();
        if (methods.isEmpty()) methods = List.of(Constants.METODO_2FA_TOTP);
        if (methods.size() == 1) {
            String method = methods.get(0);
            String message = Constants.METODO_2FA_EMAIL_OTP.equals(method)
                ? "Enviamos un código a tu correo"
                : "Ingresá el código de tu app de autenticación";
            return ResponseEntity.ok(Map.of(
                KEY_SUCCESS, true,
                "requires2fa", true,
                KEY_TEMP_TOKEN, tempToken,
                "method", method,
                KEY_MESSAGE, message
            ));
        }
        return ResponseEntity.ok(Map.of(
            KEY_SUCCESS, true,
            "requires2fa", true,
            KEY_TEMP_TOKEN, tempToken,
            "methods", methods,
            KEY_MESSAGE, "Seleccioná tu método de verificación"
        ));
    }

    private ResponseEntity<?> respuestaMultiEmpresa(Usuario usuario) {
        List<MiembroEmpresa> membresías = miembroEmpresaRepository.findByUsuarioIdAndEstado(usuario.getId(), 1);
        if (membresías.size() <= 1) return null;
        List<Map<String, Object>> empresas = membresías.stream().map(m -> {
            Map<String, Object> e = new HashMap<>();
            e.put("id", m.getEmpresa().getId());
            e.put("nombre", EmpresaNombre.mostrar(m.getEmpresa(), m.getEmpresa().getNombreEmpresa()));
            e.put("logoUrl", m.getEmpresa().getLogoUrl());
            e.put("slug", m.getEmpresa().getSlug());
            e.put("estadoEmpresa", m.getEmpresa().getEstadoEmpresa());
            e.put("rol", m.getRolEnEmpresa());
            return e;
        }).toList();
        String selToken = jwtUtil.generateEmpresaSelectionToken(usuario.getCorreo(), usuario.getId());
        return ResponseEntity.ok(Map.of(
            KEY_SUCCESS, true,
            "requiresEmpresaSelection", true,
            "empresas", empresas,
            KEY_TEMP_TOKEN, selToken,
            KEY_MESSAGE, "Seleccioná el negocio al que querés acceder"
        ));
    }
}
