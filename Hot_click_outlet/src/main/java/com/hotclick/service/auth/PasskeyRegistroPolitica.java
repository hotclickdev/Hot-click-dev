package com.hotclick.service.auth;

import com.hotclick.model.Usuario;
import com.hotclick.service.OtpService;
import com.hotclick.service.ResendEmailService;
import com.hotclick.service.SecurityAuditService;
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

import java.util.Map;

/**
 * M1: con la política ADMIN encendida, registrar una passkey (que cumple la política y deja entrar sin contraseña) pide
 * lo mismo que la primera app: contraseña actual y un código fresco del correo, avisa por correo y se audita.
 * Apagada, o para una cuenta que la política no alcanza, no hace nada: el registro sigue como hoy.
 */
@Service
public class PasskeyRegistroPolitica {

    private static final Logger log = LoggerFactory.getLogger(PasskeyRegistroPolitica.class);

    static final String METODO_AUDITORIA = "REGISTRAR_PASSKEY";
    static final String MSG_CREDENCIALES = "Contraseña o código incorrecto";
    static final String MSG_CONTRASENA = "Ingresá tu contraseña actual para registrar la llave.";

    @Autowired private AdminDosPasosPolicy adminDosPasosPolicy;
    @Autowired private AuthSupport authSupport;
    @Autowired private UsuarioService usuarioService;
    @Autowired private OtpService otpService;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private SecurityAuditService securityAuditService;
    @Autowired private ResendEmailService resendEmailService;
    @Autowired private EmailLayoutHelper layout;

    /** La cuenta del token con roles, solo si la política exige el código del correo para ella. */
    private Usuario cuentaAlcanzada(HttpServletRequest request) {
        if (!adminDosPasosPolicy.encendida()) return null;
        Usuario base = authSupport.usuarioFromRequest(request);
        return usuarioService.buscarPorIdConRoles(base.getId())
            .filter(adminDosPasosPolicy::exigeCodigoCorreoAlEnrolar).orElse(null);
    }

    /**
     * null si puede seguir. Si no, la respuesta a devolver: sin código pedido, envía uno al correo y responde con
     * {@code requiereCodigoCorreo}; con contraseña o código malos, 401 genérico.
     */
    public ResponseEntity<Map<String, Object>> exigirAlIniciar(Map<String, String> body, HttpServletRequest request) {
        Usuario usuario = cuentaAlcanzada(request);
        if (usuario == null) return null;
        var limitado = authSupport.limite2faUsuario(usuario.getId());
        if (limitado != null) return ResponseEntity.status(limitado.getStatusCode()).body(Map.of("error", "Demasiados intentos. Esperá unos minutos."));
        var porFallos = authSupport.bloqueoPorFallos(usuario.getId(), request);
        if (porFallos != null) return ResponseEntity.status(porFallos.getStatusCode()).body(Map.of("error", "Demasiados intentos. Esperá unos minutos."));

        String contrasena = valor(body, "contrasena");
        boolean contrasenaOk = contrasena != null && usuario.getContrasenaHash() != null
            && passwordEncoder.matches(contrasena, usuario.getContrasenaHash());
        if (!contrasenaOk) {
            authSupport.registrarFalloCredencial(usuario.getId(), request);
            return ResponseEntity.status(401).body(Map.of(
                "error", contrasena == null ? MSG_CONTRASENA : MSG_CREDENCIALES, "requiereContrasena", true));
        }
        String codigo = valor(body, "codigoCorreo");
        if (codigo == null) {
            try {
                otpService.enviarOtp(usuario, Constants.OTP_TIPO_2FA_LOGIN);
            } catch (RuntimeException e) {
                log.warn("[passkey] envío de código falló: {}", e.getClass().getSimpleName());
                return ResponseEntity.badRequest().body(Map.of("error", AuthEmailOtpHandler.MENSAJE_ENVIO_FALLIDO));
            }
            AuthAuditSupport.run(log, () -> securityAuditService.logOtpSent(usuario.getId(), usuario.getCorreo(), "/api/auth/webauthn/register/start"));
            return ResponseEntity.ok(Map.of("requiereCodigoCorreo", true));
        }
        try {
            otpService.marcarUsado(otpService.verificarOtp(usuario, Constants.OTP_TIPO_2FA_LOGIN, codigo));
        } catch (RuntimeException e) {
            authSupport.registrarFalloCredencial(usuario.getId(), request);
            AuthAuditSupport.run(log, () -> securityAuditService.log2FAFailed(usuario.getId(), usuario.getCorreo(), request, METODO_AUDITORIA));
            return ResponseEntity.status(401).body(Map.of("error", MSG_CREDENCIALES, "requiereCodigoCorreo", true));
        }
        return null;
    }

    /** Tras registrar la llave: auditoría y aviso por correo (solo para las cuentas que la política alcanza). */
    public void avisarRegistro(HttpServletRequest request) {
        Usuario usuario;
        try {
            usuario = cuentaAlcanzada(request);
        } catch (RuntimeException e) {
            log.warn("[passkey] no se pudo resolver la cuenta para el aviso: {}", e.getClass().getSimpleName());
            return;
        }
        if (usuario == null) return;
        AuthAuditSupport.run(log, () -> securityAuditService.log2FAEnabled(usuario.getId(), usuario.getCorreo(), request, METODO_AUDITORIA));
        AvisoSeguridadCorreo.enviar(resendEmailService, layout, log, usuario, "Registraste una llave de seguridad",
            "Se registró una llave de seguridad (passkey) en tu cuenta de administración.");
    }

    private static String valor(Map<String, String> body, String clave) {
        if (body == null) return null;
        String v = body.get(clave);
        return v == null || v.isBlank() ? null : v.trim();
    }
}
