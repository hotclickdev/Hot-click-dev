package com.hotclick.controller;

import com.hotclick.dto.JwtRequest;
import com.hotclick.dto.RegisterRequest;
import com.hotclick.dto.RegistroCompradorRequest;
import com.hotclick.dto.RegistroEmpresaDTO;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.dto.UpgradeEmprendedorDTO;
import com.hotclick.service.auth.AuthLoginService;
import com.hotclick.service.auth.AuthRegistrationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @Autowired private AuthRegistrationService authRegistrationService;
    @Autowired private AuthLoginService        authLoginService;
    @Autowired private com.hotclick.service.auth.ReenvioVerificacionService reenvioVerificacionService;
    @Autowired private com.hotclick.service.auth.CerrarTodasSesionesHandler cerrarTodasSesionesHandler;
    @Autowired private com.hotclick.service.auth.AuthElevarAdminHandler elevarAdminHandler;
    @Autowired private com.hotclick.service.auth.MisSesionesHandler misSesionesHandler;

    // ── Sesiones abiertas (bajo /refresh para que viaje la cookie y se sepa cuál es este equipo) ──

    @GetMapping("/refresh/sesiones")
    public ResponseEntity<ResponseDTO> misSesiones(HttpServletRequest request) {
        return misSesionesHandler.listar(request);
    }

    @PostMapping("/refresh/sesiones/{id}/cerrar")
    public ResponseEntity<ResponseDTO> cerrarSesionPropia(@PathVariable Long id, HttpServletRequest request) {
        return misSesionesHandler.cerrar(id, request);
    }

    // ── Entrar como administrador desde la sesión de comprador (cuenta ADMIN/staff, 2FA de app) ──

    @PostMapping("/elevar/iniciar")
    public ResponseEntity<ResponseDTO> elevarIniciar(HttpServletRequest request) {
        return elevarAdminHandler.iniciar(request);
    }

    @PostMapping("/elevar/verificar")
    public ResponseEntity<?> elevarVerificar(@RequestBody Map<String, String> body, HttpServletRequest request) {
        return elevarAdminHandler.verificar(body, request);
    }

    @PostMapping("/elevar/codigo-correo")
    public ResponseEntity<ResponseDTO> elevarCodigoCorreo(HttpServletRequest request) {
        return elevarAdminHandler.enviarCodigoCorreo(request);
    }

    @PostMapping("/elevar/totp/setup")
    public ResponseEntity<ResponseDTO> elevarTotpSetup(@RequestBody Map<String, String> body, HttpServletRequest request) {
        return elevarAdminHandler.setupTotp(body, request);
    }

    @PostMapping("/elevar/totp/activar")
    public ResponseEntity<ResponseDTO> elevarTotpActivar(@RequestBody Map<String, String> body, HttpServletRequest request) {
        return elevarAdminHandler.activarTotp(body, request);
    }

    // ── Registro ──────────────────────────────────────────────────────────────

    @PostMapping("/register")
    public ResponseEntity<ResponseDTO> register(@Valid @RequestBody RegisterRequest req,
                                                HttpServletRequest httpRequest) {
        return authRegistrationService.register(req, httpRequest);
    }

    /**
     * Upgrades an authenticated USUARIO_FINAL to EMPRENDEDOR by registering their business.
     * Used after social login (Clerk) when the user wants to sell on HOTCLICK.
     */
    @PostMapping("/upgrade-emprendedor")
    public ResponseEntity<ResponseDTO> upgradeEmprendedor(@RequestBody UpgradeEmprendedorDTO dto,
                                                          HttpServletRequest request,
                                                          jakarta.servlet.http.HttpServletResponse response) {
        return authRegistrationService.upgradeEmprendedor(dto, request, response);
    }

    @PostMapping("/registro-empresa")
    public ResponseEntity<ResponseDTO> registroEmpresa(@org.springframework.validation.annotation.Validated({jakarta.validation.groups.Default.class, RegistroEmpresaDTO.AltaCuenta.class}) @RequestBody RegistroEmpresaDTO dto, HttpServletRequest httpRequest) {
        return authRegistrationService.registroEmpresa(dto, httpRequest);
    }

    @PostMapping("/reenviar-codigo-negocio")
    public ResponseEntity<ResponseDTO> reenviarCodigoNegocio(HttpServletRequest request) {
        return authRegistrationService.reenviarCodigoNegocio(request);
    }

    /** QA4-004: reenvío público desde /login; respuesta genérica (no enumera cuentas). */
    @PostMapping("/reenviar-verificacion")
    public ResponseEntity<ResponseDTO> reenviarVerificacion(@RequestBody(required = false) Map<String, String> body) {
        return reenvioVerificacionService.reenviar(body == null ? null : body.get("correo"));
    }

    @PostMapping("/verificar-correo-negocio")
    public ResponseEntity<ResponseDTO> verificarCorreoNegocio(@RequestBody Map<String, String> body) {
        return authRegistrationService.verificarCorreoNegocio(body);
    }

    // ── Cambiar negocio activo desde sesión ya autenticada ───────────────────

    @PostMapping("/cambiar-negocio")
    public ResponseEntity<?> cambiarNegocio(@RequestBody Map<String, Object> body, HttpServletRequest request,
                                            jakarta.servlet.http.HttpServletResponse response) {
        return authLoginService.cambiarNegocio(body, request, response);
    }

    // ── Listar negocios del usuario autenticado ───────────────────────────────

    @GetMapping("/mis-negocios")
    public ResponseEntity<?> misNegocios(HttpServletRequest request) {
        return authLoginService.misNegocios(request);
    }

    // ── Seleccionar empresa tras login multi-negocio ──────────────────────────

    @PostMapping("/seleccionar-empresa")
    public ResponseEntity<?> seleccionarEmpresa(@RequestBody Map<String, Object> body,
                                                jakarta.servlet.http.HttpServletResponse response) {
        return authLoginService.seleccionarEmpresa(body, response);
    }

    // ── Crear segundo negocio desde cuenta existente ──────────────────────────

    @PostMapping("/nuevo-negocio")
    public ResponseEntity<?> nuevoNegocio(@org.springframework.validation.annotation.Validated @RequestBody RegistroEmpresaDTO dto, HttpServletRequest request,
                                          jakarta.servlet.http.HttpServletResponse response) {
        return authRegistrationService.nuevoNegocio(dto, request, response);
    }

    // ── Login ─────────────────────────────────────────────────────────────────

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody JwtRequest request, HttpServletRequest httpRequest) {
        return authLoginService.login(request, httpRequest);
    }

    // ── Refresh access token ──────────────────────────────────────────────────

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(@RequestBody(required = false) Map<String, String> body,
                                     HttpServletRequest request,
                                     HttpServletResponse response) {
        return authLoginService.refresh(body, request, response);
    }

    // ── Logout — revoca refresh token ─────────────────────────────────────────

    @PostMapping("/logout")
    public ResponseEntity<ResponseDTO> logout(@RequestBody(required = false) Map<String, String> body,
                                              HttpServletRequest httpRequest,
                                              HttpServletResponse response) {
        return authLoginService.logout(body, httpRequest, response);
    }

    // ── Cerrar sesión en todos los dispositivos (autenticado) ─────────────────

    @PostMapping("/cerrar-todas-sesiones")
    public ResponseEntity<ResponseDTO> cerrarTodasSesiones(HttpServletRequest httpRequest,
                                                           HttpServletResponse response) {
        return cerrarTodasSesionesHandler.cerrarTodas(httpRequest, response);
    }

    // ── Cambiar contraseña (autenticado) ──────────────────────────────────────

    @PostMapping("/change-password")
    public ResponseEntity<ResponseDTO> changePassword(@RequestBody Map<String, String> body,
                                                      HttpServletRequest request) {
        return authLoginService.changePassword(body, request);
    }

    // ── 2FA ───────────────────────────────────────────────────────────────────

    @PostMapping("/2fa/verify")
    public ResponseEntity<?> verify2FA(@RequestBody Map<String, String> body, HttpServletRequest httpRequest) {
        return authLoginService.verify2FA(body, httpRequest);
    }

    @PostMapping("/2fa/email/send")
    public ResponseEntity<ResponseDTO> sendLoginEmailOtp(@RequestBody Map<String, String> body, HttpServletRequest request) {
        return authLoginService.sendLoginEmailOtp(body, request);
    }

    @PostMapping("/2fa/email/enable")
    public ResponseEntity<ResponseDTO> enableEmailOtp(HttpServletRequest request) {
        return authLoginService.enableEmailOtp(request);
    }

    @PostMapping("/2fa/email/activate")
    public ResponseEntity<ResponseDTO> activateEmailOtp(@RequestBody Map<String, String> body,
                                                         HttpServletRequest request) {
        return authLoginService.activateEmailOtp(body, request);
    }

    @PostMapping("/2fa/email/disable")
    public ResponseEntity<ResponseDTO> disableEmailOtp(@RequestBody Map<String, String> body,
                                                        HttpServletRequest request) {
        return authLoginService.disableEmailOtp(body, request);
    }

    @PostMapping("/2fa/setup")
    public ResponseEntity<ResponseDTO> setup2FA(@RequestBody(required = false) Map<String, String> body,
                                                 HttpServletRequest request) {
        return authLoginService.setup2FA(body, request);
    }

    @PostMapping("/2fa/activate")
    public ResponseEntity<ResponseDTO> activate2FA(@RequestBody Map<String, String> body,
                                                    HttpServletRequest request) {
        return authLoginService.activate2FA(body, request);
    }

    @PostMapping("/2fa/disable")
    public ResponseEntity<ResponseDTO> disable2FA(@RequestBody(required = false) Map<String, String> body,
                                                   HttpServletRequest request) {
        return authLoginService.disable2FA(body, request);
    }

    @PostMapping("/2fa/recovery-codes/regenerate")
    public ResponseEntity<ResponseDTO> regenerateRecoveryCodes(@RequestBody Map<String, String> body,
                                                               HttpServletRequest request) {
        return authLoginService.regenerateRecoveryCodes(body, request);
    }

    @GetMapping("/2fa/status")
    public ResponseEntity<ResponseDTO> status2FA(HttpServletRequest request) {
        return authLoginService.status2FA(request);
    }

    // ── Verificación por correo ───────────────────────────────────────────────

    @PostMapping("/send-verification")
    public ResponseEntity<ResponseDTO> sendVerification(
            @Valid @RequestBody RegistroCompradorRequest registro,
            @RequestHeader(value = "X-Turnstile-Token", required = false) String turnstileToken,
            HttpServletRequest httpRequest) {
        return authLoginService.sendVerification(registro.aUsuario(), turnstileToken, httpRequest);
    }

    @PostMapping("/verify-registration")
    public ResponseEntity<ResponseDTO> verifyRegistration(@RequestBody Map<String, String> body) {
        return authLoginService.verifyRegistration(body);
    }

    // ── Recuperar contraseña ──────────────────────────────────────────────────

    @PostMapping("/forgot-password")
    public ResponseEntity<ResponseDTO> forgotPassword(@RequestBody Map<String, String> body, HttpServletRequest httpRequest) {
        return authLoginService.forgotPassword(body, httpRequest);
    }

    @PostMapping("/verify-code")
    public ResponseEntity<ResponseDTO> verifyCode(@RequestBody Map<String, String> body) {
        return authLoginService.verifyCode(body);
    }

    @PostMapping("/reset-password")
    public ResponseEntity<ResponseDTO> resetPassword(@RequestBody Map<String, String> body, HttpServletRequest httpRequest) {
        return authLoginService.resetPassword(body, httpRequest);
    }
}
