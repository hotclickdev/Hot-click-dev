package com.hotclick.service.auth;

import com.hotclick.model.CodigoOtp;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.service.OtpService;
import com.hotclick.service.ResendEmailService;
import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.SesionesUsuarioService;
import com.hotclick.service.TwoFactorService;
import com.hotclick.service.UsuarioService;
import com.hotclick.service.WebAuthnService;
import com.hotclick.service.email.EmailLayoutHelper;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** M1: registrar una passkey con la política ADMIN encendida pide contraseña y código del correo. Datos ficticios. */
@DisplayName("PasskeyRegistroPolitica")
class PasskeyRegistroPoliticaTest {

    private PasskeyRegistroPolitica p;
    private AdminDosPasosPolicy politica;
    private AuthSupport authSupport;
    private UsuarioService usuarioService;
    private OtpService otp;
    private PasswordEncoder encoder;
    private SecurityAuditService audit;
    private ResendEmailService correo;
    private TwoFactorService twoFactor;
    private SesionesUsuarioService sesiones;
    private MockHttpServletRequest req;
    private Usuario admin;

    @BeforeEach
    void preparar() {
        p = new PasskeyRegistroPolitica();
        politica = new AdminDosPasosPolicy(); // apagada, como en producción
        authSupport = mock(AuthSupport.class);
        usuarioService = mock(UsuarioService.class);
        otp = mock(OtpService.class);
        encoder = mock(PasswordEncoder.class);
        audit = mock(SecurityAuditService.class);
        correo = mock(ResendEmailService.class);
        twoFactor = mock(TwoFactorService.class);
        sesiones = mock(SesionesUsuarioService.class);
        ReflectionTestUtils.setField(p, "adminDosPasosPolicy", politica);
        ReflectionTestUtils.setField(p, "authSupport", authSupport);
        ReflectionTestUtils.setField(p, "usuarioService", usuarioService);
        ReflectionTestUtils.setField(p, "otpService", otp);
        ReflectionTestUtils.setField(p, "passwordEncoder", encoder);
        ReflectionTestUtils.setField(p, "securityAuditService", audit);
        ReflectionTestUtils.setField(p, "resendEmailService", correo);
        ReflectionTestUtils.setField(p, "layout", mock(EmailLayoutHelper.class));
        ReflectionTestUtils.setField(p, "twoFactorService", twoFactor);
        ReflectionTestUtils.setField(p, "sesionesUsuarioService", sesiones);
        req = new MockHttpServletRequest();
        admin = new Usuario();
        admin.setId(7L);
        admin.setCorreo("admin@ejemplo.test");
        admin.setContrasenaHash("hash-fict");
        Rol rol = new Rol();
        rol.setNombreRol(Constants.ROL_ADMIN);
        admin.setRoles(List.of(rol));
        when(authSupport.usuarioFromRequest(req)).thenReturn(admin);
        when(usuarioService.buscarPorIdConRoles(7L)).thenReturn(Optional.of(admin));
        when(authSupport.limite2faUsuario(7L)).thenReturn(null);
        when(authSupport.bloqueoPorFallos(7L, req)).thenReturn(null);
    }

    private void encender() {
        politica.activo = true;
        ReflectionTestUtils.setField(politica, "webAuthnService", mock(WebAuthnService.class));
    }

    @Test
    @DisplayName("apagada: no exige nada, no consulta la cuenta y no avisa")
    void apagadaNoHaceNada() {
        assertThat(p.exigirAlIniciar(Map.of("deviceName", "x"), req)).isNull();
        p.avisarRegistro(req);
        verifyNoInteractions(usuarioService, otp, audit, correo);
    }

    @Test
    @DisplayName("encendida, sin contraseña: 400 con la marca para pedirla, NO cuenta fallo y no envía código")
    void sinContrasena() {
        encender();
        ResponseEntity<Map<String, Object>> r = p.exigirAlIniciar(Map.of("deviceName", "x"), req);
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody()).containsEntry("requiereContrasena", true);
        verify(authSupport, never()).registrarFalloCredencial(any(), any());
        verify(otp, never()).enviarOtp(any(Usuario.class), anyString());
    }

    @Test
    @DisplayName("encendida, contraseña mala: 401 y cuenta el fallo")
    void contrasenaMala() {
        encender();
        when(encoder.matches("mala", "hash-fict")).thenReturn(false);
        ResponseEntity<Map<String, Object>> r = p.exigirAlIniciar(Map.of("contrasena", "mala"), req);
        assertThat(r.getStatusCode().value()).isEqualTo(401);
        verify(authSupport).registrarFalloCredencial(7L, req);
        verify(otp, never()).enviarOtp(any(Usuario.class), anyString());
    }

    @Test
    @DisplayName("encendida, contraseña buena sin código: envía el código al correo y pide escribirlo")
    void contrasenaBuenaEnviaCodigo() {
        encender();
        when(encoder.matches("buena", "hash-fict")).thenReturn(true);
        ResponseEntity<Map<String, Object>> r = p.exigirAlIniciar(Map.of("contrasena", "buena"), req);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody()).containsEntry("requiereCodigoCorreo", true);
        verify(otp).enviarOtp(admin, Constants.OTP_TIPO_2FA_LOGIN);
    }

    @Test
    @DisplayName("encendida, código malo: 401, cuenta el fallo y no deja registrar")
    void codigoMalo() {
        encender();
        when(encoder.matches("buena", "hash-fict")).thenReturn(true);
        when(otp.verificarOtp(admin, Constants.OTP_TIPO_2FA_LOGIN, "000000")).thenThrow(new IllegalArgumentException("incorrecto"));
        ResponseEntity<Map<String, Object>> r = p.exigirAlIniciar(Map.of("contrasena", "buena", "codigoCorreo", "000000"), req);
        assertThat(r.getStatusCode().value()).isEqualTo(401);
        assertThat(r.getBody()).containsEntry("requiereCodigoCorreo", true);
        verify(authSupport).registrarFalloCredencial(7L, req);
        verify(otp, never()).marcarUsado(any(CodigoOtp.class));
    }

    @Test
    @DisplayName("encendida, contraseña y código buenos: deja seguir, gasta el código y al terminar audita y avisa por correo")
    void todoBienDejaSeguirYAvisa() {
        encender();
        when(encoder.matches("buena", "hash-fict")).thenReturn(true);
        CodigoOtp codigo = new CodigoOtp();
        when(otp.verificarOtp(admin, Constants.OTP_TIPO_2FA_LOGIN, "111111")).thenReturn(codigo);

        assertThat(p.exigirAlIniciar(Map.of("contrasena", "buena", "codigoCorreo", "111111"), req)).isNull();
        verify(otp).marcarUsado(codigo);

        p.avisarRegistro(req);
        verify(audit).log2FAEnabled(7L, "admin@ejemplo.test", req, PasskeyRegistroPolitica.METODO_AUDITORIA);
        verify(correo).send(anyString(), anyString(), anyString());
    }

    private void conApp() {
        admin.setTwoFactorEnabled(true);
        admin.addMethod(Constants.METODO_2FA_TOTP);
        when(encoder.matches("buena", "hash-fict")).thenReturn(true);
    }

    @Test
    @DisplayName("N3: con app activa, el primer paso envía el código del correo y avisa que también hace falta el de la app")
    void conAppPideTambienLaApp() {
        encender();
        conApp();
        ResponseEntity<Map<String, Object>> r = p.exigirAlIniciar(Map.of("contrasena", "buena"), req);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody()).containsEntry("requiereCodigoCorreo", true).containsEntry("requiereCodigoApp", true);
    }

    @Test
    @DisplayName("N3: con app activa y sin código de la app: 400, no cuenta fallo y no gasta el código del correo")
    void conAppSinCodigoDeApp() {
        encender();
        conApp();
        ResponseEntity<Map<String, Object>> r = p.exigirAlIniciar(Map.of("contrasena", "buena", "codigoCorreo", "111111"), req);
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody()).containsEntry("requiereCodigoApp", true);
        verify(authSupport, never()).registrarFalloCredencial(any(), any());
        verify(otp, never()).verificarOtp(any(Usuario.class), anyString(), anyString());
    }

    @Test
    @DisplayName("N3: con app activa y código de la app malo: 401, cuenta el fallo y no gasta el código del correo")
    void conAppCodigoMalo() {
        encender();
        conApp();
        when(twoFactor.verifyCodeWithReplayProtection(admin, "000000")).thenReturn(false);
        ResponseEntity<Map<String, Object>> r = p.exigirAlIniciar(
            Map.of("contrasena", "buena", "codigoCorreo", "111111", "codigoApp", "000000"), req);
        assertThat(r.getStatusCode().value()).isEqualTo(401);
        verify(authSupport).registrarFalloCredencial(7L, req);
        verify(otp, never()).verificarOtp(any(Usuario.class), anyString(), anyString());
    }

    @Test
    @DisplayName("N3: con app activa, contraseña, correo y app buenos: deja seguir")
    void conAppTodoBien() {
        encender();
        conApp();
        when(twoFactor.verifyCodeWithReplayProtection(admin, "123456")).thenReturn(true);
        CodigoOtp codigo = new CodigoOtp();
        when(otp.verificarOtp(admin, Constants.OTP_TIPO_2FA_LOGIN, "111111")).thenReturn(codigo);
        assertThat(p.exigirAlIniciar(Map.of("contrasena", "buena", "codigoCorreo", "111111", "codigoApp", "123456"), req)).isNull();
        verify(otp).marcarUsado(codigo);
    }

    @Test
    @DisplayName("N3: sin app activa no se pide el código de la app")
    void sinAppNoPideApp() {
        encender();
        when(encoder.matches("buena", "hash-fict")).thenReturn(true);
        ResponseEntity<Map<String, Object>> r = p.exigirAlIniciar(Map.of("contrasena", "buena"), req);
        assertThat(r.getBody()).containsEntry("requiereCodigoApp", false);
        verify(twoFactor, never()).verifyCodeWithReplayProtection(any(Usuario.class), anyString());
    }

    @Test
    @DisplayName("N3: al registrar la llave con la política encendida se cortan las sesiones abiertas")
    void registroCortaSesiones() {
        encender();
        assertThat(p.avisarRegistro(req)).isTrue();
        verify(sesiones).cortarSesionesSoloMarca(admin);
    }

    @Test
    @DisplayName("N3: apagada, registrar la llave no corta sesiones")
    void apagadaNoCortaSesiones() {
        assertThat(p.avisarRegistro(req)).isFalse();
        verifyNoInteractions(sesiones);
    }
}
