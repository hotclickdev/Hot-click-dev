package com.hotclick.service.auth;

import com.hotclick.dto.AuthResponse;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.CodigoOtp;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.security.JwtUtil;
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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 2FA obligatorio para ADMIN, fase 2: verificación del login, activar, quitar y estado de la app. Datos ficticios. */
@DisplayName("2FA obligatorio ADMIN — verificar, activar, quitar y estado")
class AuthTotpAdminDosPasosTest {

    private static final String CLAVE = "clave-ficticia";
    private static final String CODIGO = "123456";
    private static final String CODIGO_CORREO = "222222";

    private UsuarioService usuarioService;
    private TwoFactorService twoFactor;
    private PasswordEncoder encoder;
    private AuthSupport authSupport;
    private SesionesUsuarioService sesiones;
    private WebAuthnService webAuthn;
    private SecurityAuditService audit;
    private OtpService otpService;
    private ResendEmailService correo;
    private AdminDosPasosPolicy politica;
    private AuthTotpSetupHandler setup;
    private AuthTotpVerifyHandler verificador;
    private final MockHttpServletRequest req = new MockHttpServletRequest();
    private final AuthResponse sesionAdmin = new AuthResponse();
    private final AuthResponse sesionComprador = new AuthResponse();

    @BeforeEach
    void preparar() {
        usuarioService = mock(UsuarioService.class);
        twoFactor = mock(TwoFactorService.class);
        encoder = mock(PasswordEncoder.class);
        authSupport = mock(AuthSupport.class);
        sesiones = mock(SesionesUsuarioService.class);
        webAuthn = mock(WebAuthnService.class);
        audit = mock(SecurityAuditService.class);
        politica = new AdminDosPasosPolicy();
        politica.activo = true;
        ReflectionTestUtils.setField(politica, "webAuthnService", webAuthn);

        setup = new AuthTotpSetupHandler();
        ReflectionTestUtils.setField(setup, "sesionesUsuarioService", sesiones);
        JwtUtil jwtUtil = mock(JwtUtil.class);
        otpService = mock(OtpService.class);
        correo = mock(ResendEmailService.class);
        ReflectionTestUtils.setField(setup, "otpService", otpService);
        ReflectionTestUtils.setField(setup, "securityAuditService", audit);
        ReflectionTestUtils.setField(setup, "resendEmailService", correo);
        ReflectionTestUtils.setField(setup, "layout", mock(EmailLayoutHelper.class));
        verificador = new AuthTotpVerifyHandler();
        ReflectionTestUtils.setField(verificador, "jwtUtil", jwtUtil);
        ReflectionTestUtils.setField(verificador, "otpService", otpService);
        ReflectionTestUtils.setField(verificador, "securityAuditService", audit);
        for (Object h : List.of(setup, verificador)) {
            ReflectionTestUtils.setField(h, "usuarioService", usuarioService);
            ReflectionTestUtils.setField(h, "twoFactorService", twoFactor);
            ReflectionTestUtils.setField(h, "passwordEncoder", encoder);
            ReflectionTestUtils.setField(h, "authSupport", authSupport);
            ReflectionTestUtils.setField(h, "adminDosPasosPolicy", politica);
        }

        when(jwtUtil.isTempToken("temp")).thenReturn(true);
        when(jwtUtil.extractUsername("temp")).thenReturn("admin@ejemplo.test");
        when(otpService.verificarOtp(any(), anyString(), eq(CODIGO))).thenReturn(new CodigoOtp());
        when(otpService.verificarOtp(any(), anyString(), eq(CODIGO_CORREO))).thenReturn(new CodigoOtp());
        when(encoder.matches(CLAVE, "hash-fict")).thenReturn(true);
        when(twoFactor.verifyCode(anyString(), eq(CODIGO))).thenReturn(true);
        when(twoFactor.verifyCodeWithReplayProtection(any(), eq(CODIGO))).thenReturn(true);
        when(twoFactor.reclamarTotpPendiente(any(), eq(CODIGO), any())).thenReturn(true);
        when(twoFactor.generateRecoveryCodes()).thenReturn(List.of("AAAA-1111"));
        when(twoFactor.codesToJson(any())).thenReturn("[\"hash\"]");
        when(authSupport.buildAuthResponse(any(Usuario.class))).thenReturn(sesionAdmin);
        when(authSupport.buildAuthResponseAdminSin2fa(any(Usuario.class))).thenReturn(sesionComprador);
    }

    private Usuario cuenta(String nombreRol, String... metodos) throws Exception {
        Usuario u = new Usuario();
        u.setId(7L);
        u.setCorreo("admin@ejemplo.test");
        u.setContrasenaHash("hash-fict");
        u.setEstado(1);
        Rol rol = new Rol();
        rol.setNombreRol(nombreRol);
        u.setRoles(List.of(rol));
        for (String m : metodos) u.addMethod(m);
        when(authSupport.usuarioFromRequest(any())).thenReturn(u);
        when(usuarioService.buscarPorIdConRoles(7L)).thenReturn(Optional.of(u));
        when(usuarioService.buscarPorCorreo("admin@ejemplo.test")).thenReturn(Optional.of(u));
        return u;
    }

    private Usuario conApp(String rol) throws Exception {
        Usuario u = cuenta(rol, Constants.METODO_2FA_TOTP);
        u.setTwoFactorSecret("cifrado-fict");
        return u;
    }

    private static Map<?, ?> datos(ResponseEntity<ResponseDTO> r) {
        return (Map<?, ?>) r.getBody().getData();
    }

    private ResponseEntity<?> verificarCon(String metodo) {
        return verificador.verify2FA(Map.of("tempToken", "temp", "code", CODIGO, "method", metodo), req);
    }

    @Test
    @DisplayName("login con solo código por correo: sesión de comprador auditada como degradada, nunca ADMIN")
    void correoSoloDaComprador() throws Exception {
        cuenta(Constants.ROL_ADMIN, Constants.METODO_2FA_EMAIL_OTP);
        ResponseEntity<?> r = verificarCon(Constants.METODO_2FA_EMAIL_OTP);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody()).isSameAs(sesionComprador);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
        verify(audit).logLoginDegradadoAdminSin2fa(7L, "admin@ejemplo.test", req);
    }

    @Test
    @DisplayName("login con la app, o con correo y la política apagada: sesión completa")
    void appOApagadaDanSesionCompleta() throws Exception {
        conApp(Constants.ROL_ADMIN);
        assertThat(verificarCon(Constants.METODO_2FA_TOTP).getBody()).isSameAs(sesionAdmin);
        politica.activo = false;
        cuenta(Constants.ROL_ADMIN, Constants.METODO_2FA_EMAIL_OTP);
        assertThat(verificarCon(Constants.METODO_2FA_EMAIL_OTP).getBody()).isSameAs(sesionAdmin);
        verify(authSupport, never()).buildAuthResponseAdminSin2fa(any());
    }

    @Test
    @DisplayName("H1: app + correo verificando con EMAIL_OTP da comprador; con TOTP da ADMIN")
    void appMasCorreoPorCorreoDaComprador() throws Exception {
        cuenta(Constants.ROL_ADMIN, Constants.METODO_2FA_TOTP, Constants.METODO_2FA_EMAIL_OTP);
        assertThat(verificarCon(Constants.METODO_2FA_EMAIL_OTP).getBody()).isSameAs(sesionComprador);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
        assertThat(verificarCon(Constants.METODO_2FA_TOTP).getBody()).isSameAs(sesionAdmin);
    }

    @Test
    @DisplayName("H1: passkey + correo verificando con EMAIL_OTP da comprador")
    void passkeyMasCorreoPorCorreoDaComprador() throws Exception {
        cuenta(Constants.ROL_ADMIN, Constants.METODO_2FA_EMAIL_OTP);
        when(webAuthn.tieneCredenciales("admin@ejemplo.test")).thenReturn(true);
        assertThat(verificarCon(Constants.METODO_2FA_EMAIL_OTP).getBody()).isSameAs(sesionComprador);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("H1: con la gracia vigente o apagada, app + correo por correo sigue igual que hoy (sesión completa)")
    void appMasCorreoConGraciaOApagada() throws Exception {
        cuenta(Constants.ROL_ADMIN, Constants.METODO_2FA_TOTP, Constants.METODO_2FA_EMAIL_OTP);
        politica.graciaHasta = java.time.LocalDate.now(Constants.ZONA_CR).plusDays(3).toString();
        assertThat(verificarCon(Constants.METODO_2FA_EMAIL_OTP).getBody()).isSameAs(sesionAdmin);
        politica.graciaHasta = "";
        politica.activo = false;
        assertThat(verificarCon(Constants.METODO_2FA_EMAIL_OTP).getBody()).isSameAs(sesionAdmin);
        verify(authSupport, never()).buildAuthResponseAdminSin2fa(any());
    }

    private ResponseEntity<ResponseDTO> activar(Usuario u) {
        u.setTwoFactorPendingSecret("pendiente-fict");
        return setup.activate2FA(Map.of("code", CODIGO, "contrasena", CLAVE), req);
    }

    private ResponseEntity<ResponseDTO> activarConCorreo(Usuario u, String codigoCorreo) {
        u.setTwoFactorPendingSecret("pendiente-fict");
        return setup.activate2FA(Map.of("code", CODIGO, "contrasena", CLAVE, "codigoCorreo", codigoCorreo), req);
    }

    @Test
    @DisplayName("primera app de un ADMIN: guarda y corta en un solo paso, y devuelve la sesión nueva con los códigos")
    void activarPrimeraApp() throws Exception {
        Usuario u = cuenta(Constants.ROL_ADMIN);
        // La app y los códigos ya están en la cuenta que cortarSesiones persiste.
        doAnswer(i -> {
            Usuario guardada = i.getArgument(0);
            assertThat(guardada.hasTotpEnabled()).isTrue();
            assertThat(guardada.getRecoveryCodes()).isEqualTo("[\"hash\"]");
            return null;
        }).when(sesiones).cortarSesiones(any(Usuario.class));
        ResponseEntity<ResponseDTO> r = activarConCorreo(u, CODIGO_CORREO);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(datos(r).get("auth")).isSameAs(sesionAdmin);
        assertThat(datos(r).get("recoveryCodes")).isEqualTo(List.of("AAAA-1111"));
        var orden = inOrder(otpService, sesiones, authSupport);
        orden.verify(otpService).marcarUsado(any(CodigoOtp.class));
        orden.verify(sesiones).cortarSesiones(u);
        orden.verify(authSupport).buildAuthResponse(u);
    }

    @Test
    @DisplayName("H3: la primera app de un ADMIN audita la activación y avisa al correo")
    void activarAuditaYAvisa() throws Exception {
        activarConCorreo(cuenta(Constants.ROL_ADMIN), CODIGO_CORREO);
        verify(audit).log2FAEnabled(7L, "admin@ejemplo.test", req, AuthTotpSetupHandler.METODO_AUDITORIA_APP);
        verify(correo).send(eq("admin@ejemplo.test"), anyString(), any());
    }

    @Test
    @DisplayName("H3: sin código del correo → 400; con uno malo → 401, cuenta el fallo y audita. La app no se activa")
    void activarSinCodigoCorreoValido() throws Exception {
        Usuario u = cuenta(Constants.ROL_ADMIN);
        ResponseEntity<ResponseDTO> sinCodigo = activar(u);
        assertThat(sinCodigo.getStatusCode().value()).isEqualTo(400);
        assertThat(sinCodigo.getBody().getMessage()).isEqualTo(AuthTotpSetupHandler.MSG_CODIGO_CORREO_REQUERIDO);

        when(otpService.verificarOtp(any(), anyString(), eq("999999")))
            .thenThrow(new IllegalArgumentException("Código incorrecto. 4 intento(s) restante(s)."));
        ResponseEntity<ResponseDTO> malo = activarConCorreo(u, "999999");
        assertThat(malo.getStatusCode().value()).isEqualTo(401);
        assertThat(malo.getBody().getMessage()).isEqualTo(AuthTotpSetupHandler.MSG_CODIGO_CORREO_INVALIDO);
        verify(authSupport).registrarFalloCredencial(eq(7L), any());
        verify(audit).log2FAFailed(7L, "admin@ejemplo.test", req, AuthTotpSetupHandler.METODO_AUDITORIA_CORREO);

        assertThat(u.hasTotpEnabled()).isFalse();
        verify(usuarioService, never()).guardar(any(Usuario.class));
        verifyNoInteractions(sesiones, correo);
    }

    @Test
    @DisplayName("H3: un error en el código de la app no gasta el código del correo")
    void codigoDeAppMaloNoGastaElDelCorreo() throws Exception {
        Usuario u = cuenta(Constants.ROL_ADMIN);
        when(twoFactor.verifyCode(anyString(), eq(CODIGO))).thenReturn(false);
        assertThat(activarConCorreo(u, CODIGO_CORREO).getStatusCode().value()).isEqualTo(400);
        verify(otpService, never()).verificarOtp(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("H3: el código del correo rige también durante la gracia y para una cuenta exceptuada")
    void codigoCorreoEnGraciaYExcepcion() throws Exception {
        politica.graciaHasta = LocalDate.now(Constants.ZONA_CR).plusDays(3).toString();
        assertThat(activar(cuenta(Constants.ROL_ADMIN)).getStatusCode().value()).isEqualTo(400);
        politica.graciaHasta = "";
        politica.excepciones = "7";
        assertThat(activar(cuenta(Constants.ROL_ADMIN)).getStatusCode().value()).isEqualTo(400);
    }

    private ResponseEntity<ResponseDTO> configurar() {
        when(twoFactor.generateSecret()).thenReturn("SECRETOFICTICIO");
        when(twoFactor.encryptForStorage("SECRETOFICTICIO")).thenReturn("cifrado-fict");
        when(twoFactor.buildQrUri(anyString(), anyString())).thenReturn("otpauth://totp/x");
        return setup.setup2FA(Map.of("contrasena", CLAVE), req);
    }

    @Test
    @DisplayName("H3: setup de la primera app envía el código y lo dice; si el envío falla no deja secreto pendiente")
    void setupEnviaCodigo() throws Exception {
        Usuario u = cuenta(Constants.ROL_ADMIN);
        assertThat(datos(configurar()).get("requiereCodigoCorreo")).isEqualTo(true);
        verify(otpService).enviarOtp(u, Constants.OTP_TIPO_2FA_LOGIN);

        Usuario otra = cuenta(Constants.ROL_ADMIN);
        doThrow(new IllegalStateException("smtp: detalle interno")).when(otpService).enviarOtp(any(), anyString());
        ResponseEntity<ResponseDTO> r = configurar();
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().getMessage()).doesNotContain("smtp");
        assertThat(otra.getTwoFactorPendingSecret()).isNull();
    }

    @Test
    @DisplayName("H3: con la contraseña mala el setup no envía ningún código")
    void setupConClaveMalaNoEnvia() throws Exception {
        cuenta(Constants.ROL_ADMIN);
        assertThat(setup.setup2FA(Map.of("contrasena", "otra"), req).getStatusCode().value()).isEqualTo(401);
        verify(otpService, never()).enviarOtp(any(), anyString());
    }

    @Test
    @DisplayName("apagada: setup y activar siguen igual, sin código del correo, aviso, auditoría ni recarga de la cuenta")
    void apagadaSigueIgual() throws Exception {
        politica.activo = false;
        Usuario u = cuenta(Constants.ROL_ADMIN);
        assertThat(datos(configurar()).containsKey("requiereCodigoCorreo")).isFalse();
        ResponseEntity<ResponseDTO> r = activar(u);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(datos(r)).hasSize(2);
        assertThat(datos(r).containsKey("methods")).isTrue();
        assertThat(datos(r).get("recoveryCodes")).isEqualTo(List.of("AAAA-1111"));
        verify(usuarioService, never()).buscarPorIdConRoles(any());
        verify(otpService, never()).enviarOtp(any(), anyString());
        verify(otpService, never()).verificarOtp(any(), anyString(), anyString());
        verifyNoInteractions(audit, correo, sesiones);
    }

    @Test
    @DisplayName("H6: la primera app de un ADMIN regenera los códigos aunque conservara unos; apagada los conserva")
    void codigosSiempreAlEnrolar() throws Exception {
        Usuario u = cuenta(Constants.ROL_ADMIN);
        u.setRecoveryCodes("[\"viejo\"]");
        assertThat(datos(activarConCorreo(u, CODIGO_CORREO)).get("recoveryCodes")).isEqualTo(List.of("AAAA-1111"));
        assertThat(u.getRecoveryCodes()).isEqualTo("[\"hash\"]");

        politica.activo = false;
        Usuario apagada = cuenta(Constants.ROL_ADMIN);
        apagada.setRecoveryCodes("[\"viejo\"]");
        assertThat(datos(activar(apagada)).containsKey("recoveryCodes")).isFalse();
        assertThat(apagada.getRecoveryCodes()).isEqualTo("[\"viejo\"]");
    }

    @Test
    @DisplayName("H6: si falla la sesión nueva, los códigos llegan igual; si falla el corte, no se activa nada (500)")
    void fallosNoPierdenCodigos() throws Exception {
        when(authSupport.buildAuthResponse(any(Usuario.class))).thenThrow(new IllegalStateException("bd"));
        ResponseEntity<ResponseDTO> r = activarConCorreo(cuenta(Constants.ROL_ADMIN), CODIGO_CORREO);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(datos(r).get("recoveryCodes")).isEqualTo(List.of("AAAA-1111"));
        assertThat(datos(r).containsKey("auth")).isFalse();

        doThrow(new IllegalStateException("bd")).when(sesiones).cortarSesiones(any(Usuario.class));
        assertThat(activarConCorreo(cuenta(Constants.ROL_ADMIN), CODIGO_CORREO).getStatusCode().value()).isEqualTo(500);
        verify(usuarioService, never()).guardar(any(Usuario.class));
    }

    @Test
    @DisplayName("activar no corta sesiones: rotación de la app, otro rol o política apagada")
    void activarSinCorte() throws Exception {
        assertThat(datos(activar(conApp(Constants.ROL_ADMIN))).containsKey("auth")).isFalse();
        assertThat(datos(activar(cuenta(Constants.ROL_EMPRENDEDOR))).containsKey("auth")).isFalse();
        politica.activo = false;
        assertThat(datos(activar(cuenta(Constants.ROL_ADMIN))).containsKey("auth")).isFalse();
        verifyNoInteractions(sesiones);
    }

    private ResponseEntity<ResponseDTO> quitar(String clave) {
        return setup.disable2FA(Map.of("contrasena", clave, "code", CODIGO), req);
    }

    @Test
    @DisplayName("quitar la única app: 409 y nada cambia; con credenciales malas sigue el 401 genérico")
    void quitarUnicaApp() throws Exception {
        Usuario u = conApp(Constants.ROL_ADMIN);
        assertThat(quitar("otra").getStatusCode().value()).isEqualTo(401);
        ResponseEntity<ResponseDTO> r = quitar(CLAVE);
        assertThat(r.getStatusCode().value()).isEqualTo(409);
        assertThat(r.getBody().getMessage()).isEqualTo(AuthTotpSetupHandler.MSG_APP_OBLIGATORIA);
        assertThat(u.hasTotpEnabled()).isTrue();
        verify(usuarioService, never()).guardar(any(Usuario.class));
    }

    @Test
    @DisplayName("quitar la app: permitido con passkey y con la política apagada")
    void quitarPermitido() throws Exception {
        when(webAuthn.tieneCredenciales("admin@ejemplo.test")).thenReturn(true);
        conApp(Constants.ROL_ADMIN);
        assertThat(quitar(CLAVE).getStatusCode().value()).isEqualTo(200);
        when(webAuthn.tieneCredenciales("admin@ejemplo.test")).thenReturn(false);
        politica.activo = false;
        conApp(Constants.ROL_ADMIN);
        assertThat(quitar(CLAVE).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("estado: fecha y días solo en gracia; apagada no trae el aviso ni recarga la cuenta")
    void estadoConAviso() throws Exception {
        LocalDate hasta = LocalDate.now(Constants.ZONA_CR).plusDays(7);
        politica.graciaHasta = hasta.toString();
        cuenta(Constants.ROL_ADMIN);
        Map<?, ?> enGracia = datos(setup.status2FA(req));
        assertThat(enGracia.get("adminObligatorioHasta")).isEqualTo(hasta.toString());
        assertThat(enGracia.get("adminObligatorioDias")).isEqualTo(7L);
        assertThat(enGracia.get("enabled")).isEqualTo(false);

        politica.activo = false;
        org.mockito.Mockito.clearInvocations(usuarioService);
        assertThat(datos(setup.status2FA(req)).containsKey("adminObligatorioHasta")).isFalse();
        verifyNoInteractions(usuarioService);
    }

    @Test
    @DisplayName("quitar la app: un código ya gastado da el mismo 401 y la app sigue activa")
    void quitarConCodigoRepetido() throws Exception {
        politica.activo = false;
        Usuario u = conApp(Constants.ROL_ADMIN);
        when(twoFactor.verifyCodeWithReplayProtection(any(), eq(CODIGO))).thenReturn(false);

        ResponseEntity<ResponseDTO> r = quitar(CLAVE);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        assertThat(r.getBody().getMessage()).isEqualTo(AuthTotpSetupHandler.MSG_DISABLE_CREDENCIALES);
        verify(authSupport).registrarFalloCredencial(eq(7L), any());
        assertThat(u.hasTotpEnabled()).isTrue();
        verify(usuarioService, never()).guardar(any(Usuario.class));
    }

    @Test
    @DisplayName("quitar la app: con la contraseña mala el código no se gasta")
    void quitarConContrasenaMalaNoGastaElCodigo() throws Exception {
        politica.activo = false;
        conApp(Constants.ROL_ADMIN);

        assertThat(quitar("otra").getStatusCode().value()).isEqualTo(401);

        verify(twoFactor, never()).verifyCodeWithReplayProtection(any(), anyString());
    }

    @Test
    @DisplayName("quitar la app: con las dos credenciales válidas el código se gasta una vez")
    void quitarGastaElCodigoUnaVez() throws Exception {
        politica.activo = false;
        conApp(Constants.ROL_ADMIN);

        assertThat(quitar(CLAVE).getStatusCode().value()).isEqualTo(200);

        verify(twoFactor).verifyCodeWithReplayProtection(any(), eq(CODIGO));
    }

    @Test
    @DisplayName("login con código de recuperación que otra petición ya gastó: 401 de código inválido y sin sesión")
    void loginRecuperacionYaGastada() throws Exception {
        Usuario u = conApp(Constants.ROL_ADMIN);
        u.setRecoveryCodes("[\"h1\"]");
        when(twoFactor.normalizeRecoveryCode("AAAAA-11111")).thenReturn("AAAAA11111");
        when(twoFactor.jsonToCodes("[\"h1\"]")).thenReturn(List.of("h1"));
        when(encoder.matches("AAAAA11111", "h1")).thenReturn(true);
        when(twoFactor.consumeRecoveryCode(u, List.of())).thenReturn(false);

        ResponseEntity<?> r = verificador.verify2FA(Map.of("tempToken", "temp", "recoveryCode", "AAAAA-11111"), req);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        assertThat(((ResponseDTO) r.getBody()).getMessage()).isEqualTo("Código de recuperación inválido");
        verify(authSupport).registrarFalloCredencial(eq(7L), any());
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
        verify(usuarioService, never()).guardar(any(Usuario.class));
    }

    @Test
    @DisplayName("login con código de recuperación vigente: lo gasta con consumeRecoveryCode y da la sesión")
    void loginRecuperacionVigente() throws Exception {
        politica.activo = false;
        Usuario u = conApp(Constants.ROL_ADMIN);
        u.setRecoveryCodes("[\"h1\"]");
        when(twoFactor.normalizeRecoveryCode("AAAAA-11111")).thenReturn("AAAAA11111");
        when(twoFactor.jsonToCodes("[\"h1\"]")).thenReturn(List.of("h1"));
        when(encoder.matches("AAAAA11111", "h1")).thenReturn(true);
        when(twoFactor.consumeRecoveryCode(u, List.of())).thenReturn(true);

        ResponseEntity<?> r = verificador.verify2FA(Map.of("tempToken", "temp", "recoveryCode", "AAAAA-11111"), req);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody()).isSameAs(sesionAdmin);
        verify(usuarioService, never()).guardar(any(Usuario.class));
    }
}
