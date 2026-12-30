package com.hotclick.service.auth;

import com.hotclick.dto.AuthResponse;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.CodigoOtp;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.OtpService;
import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.TwoFactorService;
import com.hotclick.service.UsuarioService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** `/api/auth/2fa/verify`: solo cuentas con 2FA clásico activo; ni method injection ni tempToken de WebAuthn. Datos ficticios. */
@DisplayName("AuthTotpVerifyHandler")
class AuthTotpVerifyHandlerTest {

    private static final String TEMP = "temp-token-fict";

    private AuthTotpVerifyHandler h;
    private UsuarioService usuarioService;
    private JwtUtil jwtUtil;
    private TwoFactorService twoFactor;
    private OtpService otpService;
    private SecurityAuditService audit;
    private AuthSupport authSupport;
    private PasswordEncoder encoder;
    private MockHttpServletRequest req;

    @BeforeEach
    void preparar() {
        h = new AuthTotpVerifyHandler();
        usuarioService = mock(UsuarioService.class);
        jwtUtil = mock(JwtUtil.class);
        twoFactor = mock(TwoFactorService.class);
        otpService = mock(OtpService.class);
        audit = mock(SecurityAuditService.class);
        authSupport = mock(AuthSupport.class);
        encoder = mock(PasswordEncoder.class);
        ReflectionTestUtils.setField(h, "usuarioService", usuarioService);
        ReflectionTestUtils.setField(h, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(h, "twoFactorService", twoFactor);
        ReflectionTestUtils.setField(h, "otpService", otpService);
        ReflectionTestUtils.setField(h, "securityAuditService", audit);
        ReflectionTestUtils.setField(h, "authSupport", authSupport);
        ReflectionTestUtils.setField(h, "passwordEncoder", encoder);
        ReflectionTestUtils.setField(h, "adminDosPasosPolicy", new AdminDosPasosPolicy()); // apagada, como en producción
        when(jwtUtil.isTempToken(TEMP)).thenReturn(true);
        when(jwtUtil.extractUsername(TEMP)).thenReturn("cuenta@ejemplo.test");
        when(authSupport.limite2faLoginUsuario(anyLong(), any())).thenReturn(null);
        when(authSupport.bloqueoPorFallos(anyLong(), any())).thenReturn(null);
        when(authSupport.ipCliente(any())).thenReturn("127.0.0.1");
        when(authSupport.buildAuthResponse(any(Usuario.class))).thenReturn(mock(AuthResponse.class));
        req = new MockHttpServletRequest();
    }

    private Usuario cuenta(String... metodos) {
        Usuario u = new Usuario();
        u.setId(7L);
        u.setCorreo("cuenta@ejemplo.test");
        u.setEstado(1);
        Rol rol = new Rol();
        rol.setNombreRol(Constants.ROL_ADMIN);
        List<Rol> lista = new ArrayList<>();
        lista.add(rol);
        u.setRoles(lista);
        for (String metodo : metodos) u.addMethod(metodo);
        when(usuarioService.buscarPorCorreo("cuenta@ejemplo.test")).thenReturn(Optional.of(u));
        return u;
    }

    private ResponseEntity<?> verificar(String method, String code, String recoveryCode) {
        Map<String, String> body = new HashMap<>();
        body.put("tempToken", TEMP);
        if (code != null) body.put("code", code);
        if (recoveryCode != null) body.put("recoveryCode", recoveryCode);
        if (method != null) body.put("method", method);
        return h.verify2FA(body, req);
    }

    // ── (a) twoFactorEnabled=false o null: 401 por cualquier método, incluso con métodos o passkey ──

    @Test
    @DisplayName("Cuenta con 2FA apagado (p. ej. ADMIN solo passkey): 401 por TOTP aunque el código sea válido")
    void dosFaApagadoTotp() {
        Usuario u = cuenta();
        u.setTwoFactorEnabled(false);
        when(twoFactor.verifyCodeWithReplayProtection(any(Usuario.class), anyString())).thenReturn(true);

        ResponseEntity<?> r = verificar(Constants.METODO_2FA_TOTP, "123456", null);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        assertThat(((ResponseDTO) r.getBody()).getMessage()).isEqualTo("Token inválido o expirado");
        verify(twoFactor, never()).verifyCodeWithReplayProtection(any(Usuario.class), anyString());
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("Cuenta con 2FA apagado pero métodos inconsistentes: 401 por EMAIL_OTP, método no inyectado")
    void dosFaApagadoEmailOtp() {
        Usuario u = cuenta();
        u.setTwoFactorMethods(Constants.METODO_2FA_EMAIL_OTP); // estado inconsistente, sin 2FA activo
        u.setTwoFactorEnabled(false);
        CodigoOtp otp = new CodigoOtp();
        when(otpService.verificarOtp(any(Usuario.class), anyString(), anyString())).thenReturn(otp);

        ResponseEntity<?> r = verificar(Constants.METODO_2FA_EMAIL_OTP, "123456", null);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        assertThat(((ResponseDTO) r.getBody()).getMessage()).isEqualTo("Token inválido o expirado");
        verify(otpService, never()).verificarOtp(any(Usuario.class), anyString(), anyString());
        verify(otpService, never()).marcarUsado(any(CodigoOtp.class));
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("Cuenta con 2FA apagado: 401 también con código de recuperación (tempToken de WebAuthn no recupera sesión)")
    void dosFaApagadoCodigoRecuperacion() {
        Usuario u = cuenta();
        u.setTwoFactorEnabled(false);
        u.setRecoveryCodes("[\"h1\"]");
        when(twoFactor.normalizeRecoveryCode(anyString())).thenAnswer(i -> i.getArgument(0));
        when(twoFactor.jsonToCodes("[\"h1\"]")).thenReturn(List.of("h1"));
        when(encoder.matches(anyString(), anyString())).thenReturn(true);
        when(twoFactor.consumeRecoveryCode(any(Usuario.class), any())).thenReturn(true);

        ResponseEntity<?> r = verificar(null, null, "AAAAA-11111");

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        assertThat(((ResponseDTO) r.getBody()).getMessage()).isEqualTo("Token inválido o expirado");
        verify(twoFactor, never()).consumeRecoveryCode(any(Usuario.class), any());
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("Cuenta con twoFactorEnabled=null: 401 genérico, nunca sesión")
    void dosFaNulo() {
        Usuario u = cuenta(Constants.METODO_2FA_TOTP);
        u.setTwoFactorEnabled(null);

        ResponseEntity<?> r = verificar(Constants.METODO_2FA_TOTP, "123456", null);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    // ── (b) EMAIL_OTP: 400 siempre que !hasEmailOtpEnabled(), sin importar twoFactorEnabled ──

    @Test
    @DisplayName("EMAIL_OTP con 2FA activo pero solo TOTP: 400, método no habilitado")
    void emailOtpSinHabilitar() {
        cuenta(Constants.METODO_2FA_TOTP);

        ResponseEntity<?> r = verificar(Constants.METODO_2FA_EMAIL_OTP, "123456", null);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(((ResponseDTO) r.getBody()).getMessage()).isEqualTo("Método EMAIL_OTP no habilitado para esta cuenta");
        verify(otpService, never()).verificarOtp(any(Usuario.class), anyString(), anyString());
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("EMAIL_OTP sin campo methods (compatibilidad hacia atrás): 400")
    void emailOtpSinMethods() {
        Usuario u = cuenta();
        u.setTwoFactorEnabled(true);

        ResponseEntity<?> r = verificar(Constants.METODO_2FA_EMAIL_OTP, "123456", null);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(((ResponseDTO) r.getBody()).getMessage()).isEqualTo("Método EMAIL_OTP no habilitado para esta cuenta");
    }

    // ── (c) Cuentas válidas con 2FA activo siguen autenticando ──

    @Test
    @DisplayName("TOTP correcto: 200 con sesión y auditoría de éxito")
    void totpCorrecto() {
        Usuario u = cuenta(Constants.METODO_2FA_TOTP);
        when(twoFactor.verifyCodeWithReplayProtection(u, "123456")).thenReturn(true);

        ResponseEntity<?> r = verificar(Constants.METODO_2FA_TOTP, "123456", null);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(authSupport).buildAuthResponse(u);
        verify(audit).log2FASuccess(eq(7L), anyString(), any(), eq("TOTP"));
        verify(usuarioService).resetearIntentosFallidos(eq(7L), any());
    }

    @Test
    @DisplayName("EMAIL_OTP habilitado y correcto: 200 con sesión, OTP marcado como usado")
    void emailOtpHabilitadoCorrecto() {
        Usuario u = cuenta(Constants.METODO_2FA_EMAIL_OTP);
        CodigoOtp otp = new CodigoOtp();
        when(otpService.verificarOtp(u, Constants.OTP_TIPO_2FA_LOGIN, "123456")).thenReturn(otp);

        ResponseEntity<?> r = verificar(Constants.METODO_2FA_EMAIL_OTP, "123456", null);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(otpService).marcarUsado(otp);
        verify(authSupport).buildAuthResponse(u);
        verify(audit).log2FASuccess(eq(7L), anyString(), any(), eq("EMAIL_OTP"));
    }

    @Test
    @DisplayName("Código de recuperación correcto: 200, se gasta con consumeRecoveryCode y da sesión")
    void codigoRecuperacionCorrecto() {
        Usuario u = cuenta(Constants.METODO_2FA_TOTP);
        u.setRecoveryCodes("[\"h1\",\"h2\"]");
        when(twoFactor.normalizeRecoveryCode("AAAAA-11111")).thenReturn("AAAAA11111");
        when(twoFactor.jsonToCodes("[\"h1\",\"h2\"]")).thenReturn(List.of("h1", "h2"));
        when(encoder.matches("AAAAA11111", "h1")).thenReturn(false);
        when(encoder.matches("AAAAA11111", "h2")).thenReturn(true);
        when(twoFactor.consumeRecoveryCode(eq(u), eq(List.of("h1")))).thenReturn(true);

        ResponseEntity<?> r = verificar(null, null, "AAAAA-11111");

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(twoFactor).consumeRecoveryCode(u, List.of("h1"));
        verify(authSupport).buildAuthResponse(u);
        verify(audit).log2FASuccess(eq(7L), anyString(), any(), eq("RECOVERY_CODE"));
    }
}
