package com.hotclick.service.auth;

import com.hotclick.service.telegram.TelegramTexto;
import com.hotclick.dto.AuthResponse;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.CodigoOtp;
import com.hotclick.model.Usuario;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.OtpService;
import com.hotclick.service.SecurityAuditService;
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

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class AuthTotpVerifyHandler {

    private static final Logger log = LoggerFactory.getLogger(AuthTotpVerifyHandler.class);

    @Autowired private UsuarioService              usuarioService;
    @Autowired private JwtUtil                     jwtUtil;
    @Autowired private TwoFactorService            twoFactorService;
    @Autowired private PasswordEncoder             passwordEncoder;
    @Autowired private OtpService                  otpService;
    @Autowired private SecurityAuditService        securityAuditService;
    @Autowired private AuthSupport                 authSupport;
    @Autowired private AdminDosPasosPolicy         adminDosPasosPolicy;

    /**
     * Sesión tras un segundo factor correcto. Un ADMIN que solo tiene el código por correo no cumple la política
     * (apagada por defecto): recibe la sesión de comprador para enrolar la app, auditada como degradada.
     */
    private AuthResponse sesionTrasVerificar(Usuario usuario, HttpServletRequest httpRequest, String metodo) {
        boolean soloCorreoNoBasta = Constants.METODO_2FA_EMAIL_OTP.equals(metodo) && adminDosPasosPolicy.correoNoBasta(usuario);
        if (!soloCorreoNoBasta && !adminDosPasosPolicy.exigeSegundoFactor(usuario)) return authSupport.buildAuthResponse(usuario);
        log.info("[admin-2fa] ADMIN sin segundo factor fuerte verificado recibe sesión de comprador userId={}", usuario.getId());
        AuthAuditSupport.run(log, () -> securityAuditService.logLoginDegradadoAdminSin2fa(usuario.getId(), usuario.getCorreo(), httpRequest));
        return authSupport.buildAuthResponseAdminSin2fa(usuario);
    }

    public ResponseEntity<?> verify2FA(Map<String, String> body, HttpServletRequest httpRequest) {
        String tempToken    = body.get("tempToken");
        String code         = body.get("code");
        String recoveryCode = body.get("recoveryCode");
        // 'method' tells backend which factor to verify: TOTP (default) or EMAIL_OTP
        String method       = body.getOrDefault("method", Constants.METODO_2FA_TOTP);

        if (tempToken == null || (code == null && recoveryCode == null)) {
            return ResponseEntity.badRequest().body(ResponseDTO.error("Datos incompletos"));
        }
        try {
            if (!jwtUtil.isTempToken(tempToken)) {
                return ResponseEntity.status(401).body(ResponseDTO.error("Token inválido o expirado"));
            }

            String correo = jwtUtil.extractUsername(tempToken);
            Optional<Usuario> opt = usuarioService.buscarPorCorreo(correo);
            if (opt.isEmpty()) {
                return ResponseEntity.status(401).body(ResponseDTO.error("Credenciales inválidas"));
            }

            Usuario usuario = opt.get();

            var limitado = authSupport.limite2faLoginUsuario(usuario.getId(), httpRequest);
            if (limitado != null) return limitado;
            var porFallos = authSupport.bloqueoPorFallos(usuario.getId(), httpRequest);
            if (porFallos != null) return porFallos;

            if (usuario.getBloqueadoHasta() != null && LocalDateTime.now(Constants.ZONA_CR).isBefore(usuario.getBloqueadoHasta())) {
                return ResponseEntity.status(403).body(ResponseDTO.error(
                    "Cuenta temporalmente bloqueada. Intentá más tarde."));
            }

            // Cuenta que dejó de estar activa entre la contraseña y el 2FA: respuesta genérica, sin gastar el
            // código de recuperación ni contar un intento fallido.
            if (!AuthSupport.estaActiva(usuario)) {
                return ResponseEntity.status(401).body(ResponseDTO.error(CuentaNoActivaException.MENSAJE));
            }

            // Solo cuentas con 2FA clásico activo usan este endpoint: bloquea el uso de un tempToken emitido
            // para WebAuthn contra /2fa/verify (mensaje genérico, sin revelar el estado de la cuenta).
            if (!Boolean.TRUE.equals(usuario.getTwoFactorEnabled())) {
                return ResponseEntity.status(401).body(ResponseDTO.error("Token inválido o expirado"));
            }

            // ── Códigos de recuperación (method-agnostic) ─────────────────────
            if (recoveryCode != null && !recoveryCode.isBlank()) {
                String normalized = twoFactorService.normalizeRecoveryCode(recoveryCode);
                List<String> stored = new ArrayList<>(twoFactorService.jsonToCodes(usuario.getRecoveryCodes()));
                int matchIdx = -1;
                for (int i = 0; i < stored.size(); i++) {
                    if (passwordEncoder.matches(normalized, stored.get(i))) { matchIdx = i; break; }
                }
                // El código se gasta con un solo UPDATE condicional: si dos peticiones llegan a la vez con el mismo
                // código, solo la que cambia la fila entra; la otra recibe el mismo rechazo que un código inválido.
                if (matchIdx >= 0) stored.remove(matchIdx);
                if (matchIdx < 0 || !twoFactorService.consumeRecoveryCode(usuario, stored)) {
                    authSupport.registrarFalloCredencial(usuario.getId(), httpRequest);
                    log.warn("[2FA] Código de recuperación inválido para userId={}", usuario.getId());
                    AuthAuditSupport.run(log, () -> securityAuditService.log2FAFailed(usuario.getId(), usuario.getCorreo(), httpRequest, "RECOVERY_CODE"));
                    return ResponseEntity.status(401).body(ResponseDTO.error("Código de recuperación inválido"));
                }
                usuarioService.resetearIntentosFallidos(usuario.getId(), authSupport.ipCliente(httpRequest));
                log.info("[2FA] Login por recovery code userId={}. Restantes: {}", usuario.getId(), stored.size());
                AuthAuditSupport.run(log, () -> securityAuditService.log2FASuccess(usuario.getId(), usuario.getCorreo(), httpRequest, "RECOVERY_CODE"));
                return ResponseEntity.ok(sesionTrasVerificar(usuario, httpRequest, "RECOVERY_CODE"));
            }

            // ── Verificación según método seleccionado ────────────────────────
            if (Constants.METODO_2FA_EMAIL_OTP.equals(method)) {
                // Validate that the user actually has EMAIL_OTP enabled to prevent method injection
                if (!usuario.hasEmailOtpEnabled()) {
                    return ResponseEntity.status(400).body(ResponseDTO.error("Método EMAIL_OTP no habilitado para esta cuenta"));
                }
                try {
                    CodigoOtp otp = otpService.verificarOtp(
                        usuario, Constants.OTP_TIPO_2FA_LOGIN, code);
                    otpService.marcarUsado(otp);
                    usuarioService.resetearIntentosFallidos(usuario.getId(), authSupport.ipCliente(httpRequest));
                    log.info("[2FA] Login por EMAIL_OTP exitoso userId={}", usuario.getId());
                    AuthAuditSupport.run(log, () -> securityAuditService.log2FASuccess(usuario.getId(), usuario.getCorreo(), httpRequest, "EMAIL_OTP"));
                    return ResponseEntity.ok(sesionTrasVerificar(usuario, httpRequest, Constants.METODO_2FA_EMAIL_OTP));
                } catch (RuntimeException e) {
                    authSupport.registrarFalloCredencial(usuario.getId(), httpRequest);
                    AuthAuditSupport.run(log, () -> securityAuditService.log2FAFailed(usuario.getId(), usuario.getCorreo(), httpRequest, "EMAIL_OTP"));
                    return ResponseEntity.status(401).body(ResponseDTO.error(e.getMessage()));
                }
            }

            // Default: TOTP with replay protection
            if (!twoFactorService.verifyCodeWithReplayProtection(usuario, code)) {
                authSupport.registrarFalloCredencial(usuario.getId(), httpRequest);
                log.warn("[2FA] TOTP incorrecto o replay para userId={}", usuario.getId());
                AuthAuditSupport.run(log, () -> securityAuditService.log2FAFailed(usuario.getId(), usuario.getCorreo(), httpRequest, "TOTP"));
                return ResponseEntity.status(401).body(ResponseDTO.error("Código incorrecto o expirado"));
            }

            usuarioService.resetearIntentosFallidos(usuario.getId(), authSupport.ipCliente(httpRequest));
            log.info("[2FA] TOTP login exitoso userId={}", usuario.getId());
            AuthAuditSupport.run(log, () -> securityAuditService.log2FASuccess(usuario.getId(), usuario.getCorreo(), httpRequest, "TOTP"));
            return ResponseEntity.ok(sesionTrasVerificar(usuario, httpRequest, Constants.METODO_2FA_TOTP));

        } catch (Exception e) {
            log.error("[2FA] verify error: {}", e.getClass().getSimpleName(), TelegramTexto.paraLog(e));
            return ResponseEntity.status(401).body(ResponseDTO.error("Token expirado o inválido"));
        }
    }
}
