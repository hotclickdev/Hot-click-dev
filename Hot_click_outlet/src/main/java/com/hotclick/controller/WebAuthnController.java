package com.hotclick.controller;

import com.hotclick.dto.AuthResponse;
import com.hotclick.repository.PermisoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.RefreshTokenService;
import com.hotclick.service.WebAuthnService;
import com.hotclick.service.auth.AuthSupport;
import com.hotclick.service.auth.PasskeyLoginLimite;
import com.hotclick.service.auth.PasskeyRegistroPolitica;
import org.springframework.beans.factory.annotation.Autowired;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/auth/webauthn")
public class WebAuthnController {

    private final WebAuthnService     webAuthnService;
    private final UsuarioRepository   usuarioRepo;
    private final JwtUtil             jwtUtil;
    private final RefreshTokenService refreshTokenService;
    private final PermisoRepository   permisoRepository;
    private final AuthSupport         authSupport;
    /** M1: con el 2FA obligatorio de ADMIN encendido, registrar una llave pide contraseña y código del correo. */
    @Autowired private PasskeyRegistroPolitica passkeyPolitica;
    @Autowired private PasskeyLoginLimite loginLimite;

    public WebAuthnController(WebAuthnService webAuthnService,
                              UsuarioRepository usuarioRepo,
                              JwtUtil jwtUtil,
                              RefreshTokenService refreshTokenService,
                              PermisoRepository permisoRepository,
                              AuthSupport authSupport) {
        this.webAuthnService     = webAuthnService;
        this.usuarioRepo         = usuarioRepo;
        this.jwtUtil             = jwtUtil;
        this.refreshTokenService = refreshTokenService;
        this.permisoRepository   = permisoRepository;
        this.authSupport         = authSupport;
    }

    // ── Registro (requiere estar autenticado como ADMIN) ─────────────────

    @PostMapping("/register/start")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> registerStart(
            @RequestBody Map<String, String> body,
            Authentication authentication,
            HttpServletRequest request) {
        String email = authentication.getName();
        try {
            var exigencia = passkeyPolitica.exigirAlIniciar(body, request);
            if (exigencia != null) return exigencia;
            String deviceName = body.getOrDefault("deviceName", "Llave de seguridad");
            String options = webAuthnService.startRegistration(email, deviceName);
            return ResponseEntity.ok(Map.of("options", options));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    @PostMapping("/register/finish")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> registerFinish(
            @RequestBody Map<String, String> body,
            Authentication authentication,
            HttpServletRequest request) {
        String email = authentication.getName();
        try {
            String response   = body.get("response");
            String deviceName = body.getOrDefault("deviceName", "Llave de seguridad");
            webAuthnService.finishRegistration(email, response, deviceName);
            boolean sesionesCerradas = passkeyPolitica.avisarRegistro(request);
            return ResponseEntity.ok(Map.of("success", true, "sesionesCerradas", sesionesCerradas));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    // ── Autenticación (público — paso 2 del login para ADMIN) ───────────

    static final String MSG_SOLICITUD_INVALIDA = "No se pudo iniciar el acceso con la llave de seguridad.";
    static final String MSG_LIMITE = "Demasiados intentos. Esperá un momento antes de volver a intentar.";

    /**
     * Pública: con tope por IP (RateLimitingFilter) y por correo + IP, más un tope global por correo. La respuesta
     * es la misma exista o no la cuenta y tenga o no llaves: ni el mensaje de error ni las opciones permiten
     * averiguarlo.
     */
    @PostMapping("/login/start")
    public ResponseEntity<?> loginStart(@RequestBody Map<String, String> body,
                                        jakarta.servlet.http.HttpServletRequest httpRequest) {
        String email = PasskeyLoginLimite.normalizar(body == null ? null : body.get("email"));
        if (email == null) return ResponseEntity.badRequest().body(Map.of("error", MSG_SOLICITUD_INVALIDA));
        if (!loginLimite.permitido(email, authSupport.ipCliente(httpRequest))) return ResponseEntity.status(429).body(Map.of("error", MSG_LIMITE));
        try {
            String options = webAuthnService.startAuthentication(body.get("email").trim());
            return ResponseEntity.ok(Map.of("options", options));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", MSG_SOLICITUD_INVALIDA));
        }
    }

    @PostMapping("/login/finish")
    public ResponseEntity<?> loginFinish(@RequestBody Map<String, String> body,
                                         jakarta.servlet.http.HttpServletRequest httpRequest) {
        try {
            String email    = body.get("email");
            String response = body.get("response");
            // La cuenta es la dueña de la llave que firmó (sale de la verificación), no la que diga el cuerpo.
            var verificado  = webAuthnService.finishAuthentication(email, response);
            if (verificado.isEmpty()) return ResponseEntity.status(401).body(Map.of("error", "Autenticación WebAuthn fallida"));

            var usuario = usuarioRepo.findByCorreo(verificado.get())
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado"));
            // Solo cuentas activas reciben token; el catch devuelve el mismo 401 genérico de una huella inválida.
            authSupport.exigirCuentaActiva(usuario);

            // Login completo con llave de seguridad: pone en 0 los intentos fallidos (igual que un login completo).
            // Va antes de emitir tokens: si ese UPDATE falla, el catch responde 401 y no queda refresh token huérfano.
            // La limpieza de los buckets del rate limit (LiberadorFallos) corre tras el commit y no propaga errores.
            authSupport.autenticacionCompleta(usuario.getId(), httpRequest);

            String rol         = usuario.getRoles().isEmpty() ? "USUARIO_FINAL" : usuario.getRoles().get(0).getNombreRol();
            AuthSupport.EmpresaActiva activa = AuthSupport.EmpresaActiva.oPrincipal(authSupport.empresaActiva(usuario, rol), usuario, rol);
            rol = activa.rol();
            String empresaSlug = activa.slug();
            String empresaNom  = activa.nombre();
            List<String> perms = permisoRepository.findPermisosByUsuarioId(usuario.getId());

            String accessToken = jwtUtil.generateTokenFull(
                usuario.getCorreo(), usuario.getId(), rol, activa.id(), empresaSlug, perms);
            refreshTokenService.crear(usuario);

            String nombre = usuario.getNombre() != null ? usuario.getNombre() : usuario.getCorreo().split("@")[0];
            AuthResponse auth = new AuthResponse(accessToken, null, usuario.getId(), usuario.getCorreo(), rol, nombre);
            auth.setEmpresaId(activa.id());
            auth.setEmpresaSlug(empresaSlug);
            auth.setEmpresaNombre(empresaNom);
            auth.setPermisos(perms);
            authSupport.aplicarRolEquipo(auth, usuario.getId(), activa.id(), perms);
            return ResponseEntity.ok(auth);
        } catch (Exception e) {
            return ResponseEntity.status(401).body(Map.of("error", "Autenticación WebAuthn fallida"));
        }
    }

    // ── Consultar si el usuario tiene credenciales registradas ──────────────

    @GetMapping("/credentials")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> listCredentials(Authentication authentication) {
        String email = authentication.getName();
        boolean tiene = webAuthnService.tieneCredenciales(email);
        return ResponseEntity.ok(Map.of("hasCredentials", tiene));
    }
}
