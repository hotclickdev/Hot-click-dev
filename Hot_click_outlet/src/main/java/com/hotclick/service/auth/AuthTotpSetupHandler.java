package com.hotclick.service.auth;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Usuario;
import com.hotclick.service.SesionesUsuarioService;
import com.hotclick.service.TwoFactorService;
import com.hotclick.service.UsuarioService;
import com.hotclick.utils.Constants;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class AuthTotpSetupHandler {

    @Autowired private UsuarioService              usuarioService;
    @Autowired private TwoFactorService            twoFactorService;
    @Autowired private PasswordEncoder             passwordEncoder;
    @Autowired private AuthSupport                 authSupport;
    @Autowired private AdminDosPasosPolicy         adminDosPasosPolicy;
    @Autowired private SesionesUsuarioService      sesionesUsuarioService;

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
     * Primera app de una cuenta ADMIN: corta las sesiones abiertas antes (nacieron sin este factor) y agrega a la
     * respuesta la sesión nueva de este navegador en {@code auth}, para que quien enroló siga adentro.
     */
    private void renovarSesionAdmin(Usuario usuario, boolean yaTeniaApp, Map<String, Object> datos) {
        if (yaTeniaApp) return;
        cuentaParaPolitica(usuario).filter(adminDosPasosPolicy::cortaSesionesAlEnrolar).ifPresent(cuenta -> {
            sesionesUsuarioService.cortarSesiones(cuenta);
            datos.put("auth", authSupport.buildAuthResponse(cuenta));
        });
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
                if (!contrasenaOk || !codigoOk) {
                    authSupport.registrarFalloCredencial(usuario.getId(), request);
                    return ResponseEntity.status(401).body(ResponseDTO.error(MSG_DISABLE_CREDENCIALES));
                }
            } else if (!contrasenaOk) {
                authSupport.registrarFalloCredencial(usuario.getId(), request);
                return ResponseEntity.status(401).body(ResponseDTO.error(MSG_CONTRASENA_REQUERIDA));
            }
            String plainSecret  = twoFactorService.generateSecret();
            String encSecret    = twoFactorService.encryptForStorage(plainSecret);  // AES-256-GCM
            usuario.setTwoFactorPendingSecret(encSecret);   // pendiente: no reemplaza al vigente hasta activar
            usuarioService.guardar(usuario);
            String qrUri = twoFactorService.buildQrUri(usuario.getCorreo(), plainSecret);  // QR uses plaintext
            return ResponseEntity.ok(ResponseDTO.success(
                "Escanea el código QR con Google Authenticator y luego ingresá el código para activar",
                Map.of("secret", plainSecret, "qrUri", qrUri)  // return plaintext for manual entry
            ));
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
            if (!twoFactorService.verifyCode(porActivar, code)) {
                return ResponseEntity.status(400).body(ResponseDTO.error("Código incorrecto o expirado"));
            }
            // El código validó: recién ahora el secreto pendiente pasa a ser el vigente.
            usuario.setTwoFactorSecret(porActivar);
            usuario.setTwoFactorPendingSecret(null);
            usuario.setTotpLastUsedOtp(null);
            usuario.setTotpLastUsedAt(null);
            // Register TOTP as an active method
            boolean yaTeniaApp = usuario.hasTotpEnabled();
            usuario.addMethod(Constants.METODO_2FA_TOTP);
            Map<String, Object> datos = new HashMap<>();
            datos.put("methods", usuario.getActiveMethods());

            // Generate recovery codes only when activating for the first time
            if (usuario.getRecoveryCodes() == null || usuario.getRecoveryCodes().isBlank()) {
                List<String> plainCodes  = twoFactorService.generateRecoveryCodes();
                List<String> hashedCodes = plainCodes.stream()
                        .map(c -> passwordEncoder.encode(twoFactorService.normalizeRecoveryCode(c)))
                        .collect(Collectors.toList());
                usuario.setRecoveryCodes(twoFactorService.codesToJson(hashedCodes));
                usuarioService.guardar(usuario);
                datos.put("recoveryCodes", plainCodes);
                renovarSesionAdmin(usuario, yaTeniaApp, datos);
                return ResponseEntity.ok(ResponseDTO.success(
                    "Autenticación de dos factores (App) activada correctamente", datos));
            }
            usuarioService.guardar(usuario);
            renovarSesionAdmin(usuario, yaTeniaApp, datos);
            return ResponseEntity.ok(ResponseDTO.success("App de autenticación añadida correctamente", datos));
        } catch (SecurityException e) {
            return ResponseEntity.status(401).body(ResponseDTO.error(e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(ResponseDTO.error("Error al activar 2FA"));
        }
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
