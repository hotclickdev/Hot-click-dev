package com.hotclick.service.auth;

import com.hotclick.dto.AuthResponse;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.CodigoOtp;
import com.hotclick.model.Rol;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** "Entrar como administrador" desde la sesión de comprador: elegibilidad, TOTP, bloqueo y primer enrolamiento. Datos ficticios. */
@DisplayName("AuthElevarAdminHandler")
class AuthElevarAdminHandlerTest {

    private static final String JWT = "jwt-comprador-fict";

    private AuthElevarAdminHandler h;
    private UsuarioService usuarioService;
    private JwtUtil jwtUtil;
    private TwoFactorService twoFactor;
    private OtpService otpService;
    private SecurityAuditService audit;
    private AuthSupport authSupport;
    private PasswordEncoder encoder;
    private ResendEmailService correo;
    private MockHttpServletRequest req;
    private AdminDosPasosPolicy politica;
    private SesionesUsuarioService sesiones;

    @BeforeEach
    void preparar() {
        h = new AuthElevarAdminHandler();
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
        correo = mock(ResendEmailService.class);
        ReflectionTestUtils.setField(h, "resendEmailService", correo);
        ReflectionTestUtils.setField(h, "layout", mock(EmailLayoutHelper.class));
        politica = new AdminDosPasosPolicy(); // apagada, como en producción
        sesiones = mock(SesionesUsuarioService.class);
        ReflectionTestUtils.setField(h, "adminDosPasosPolicy", politica);
        ReflectionTestUtils.setField(h, "sesionesUsuarioService", sesiones);
        req = new MockHttpServletRequest();
        req.addHeader("Authorization", "Bearer " + JWT);
        when(jwtUtil.isSesionCompradorToken(JWT)).thenReturn(true);
        when(jwtUtil.extractUserId(JWT)).thenReturn(7L);
        when(authSupport.limite2faLoginUsuario(anyLong(), any())).thenReturn(null);
        when(authSupport.bloqueoPorFallos(anyLong(), any())).thenReturn(null);
        when(authSupport.buildAuthResponse(any(Usuario.class))).thenReturn(mock(AuthResponse.class));
        // Emula el reclamo atómico del pendiente: actualiza la copia en memoria como el TwoFactorService real.
        when(twoFactor.reclamarTotpPendiente(any(Usuario.class), anyString(), any())).thenAnswer(inv -> {
            Usuario u = inv.getArgument(0);
            String code = ((String) inv.getArgument(1)).replaceAll("\\s+", "");
            String metodos = u.getTwoFactorMethods();
            if (metodos == null || metodos.isBlank()) metodos = Constants.METODO_2FA_TOTP;
            else if (!metodos.contains(Constants.METODO_2FA_TOTP)) metodos = metodos + "," + Constants.METODO_2FA_TOTP;
            u.setTwoFactorSecret(u.getTwoFactorPendingSecret());
            u.setTwoFactorPendingSecret(null);
            u.setTwoFactorEnabled(true);
            u.setTwoFactorMethods(metodos);
            u.setRecoveryCodes(inv.getArgument(2));
            u.setTotpLastUsedOtp(code);
            u.setTotpLastUsedAt(java.time.LocalDateTime.now());
            return true;
        });
    }

    private Usuario cuenta(boolean conTotp, String... roles) {
        Usuario u = new Usuario();
        u.setId(7L);
        u.setCorreo("admin@ejemplo.test");
        u.setEstado(1);
        List<Rol> lista = new ArrayList<>();
        for (String nombre : roles) {
            Rol r = new Rol();
            r.setNombreRol(nombre);
            lista.add(r);
        }
        u.setRoles(lista);
        if (conTotp) {
            u.setTwoFactorSecret("secreto-cifrado-fict");
            u.addMethod(Constants.METODO_2FA_TOTP);
        }
        when(usuarioService.buscarPorIdConRoles(7L)).thenReturn(Optional.of(u));
        return u;
    }

    @Test
    @DisplayName("Cuenta que no es ADMIN ni staff: rechazada en todos los pasos")
    void noAdminRechazado() {
        cuenta(true, Constants.ROL_EMPRENDEDOR);
        assertThat(h.iniciar(req).getStatusCode().value()).isEqualTo(403);
        assertThat(h.verificar(Map.of("code", "123456"), req).getStatusCode().value()).isEqualTo(403);
        assertThat(h.enviarCodigoCorreo(req).getStatusCode().value()).isEqualTo(403);
        assertThat(h.setupTotp(Map.of("codigoCorreo", "123456"), req).getStatusCode().value()).isEqualTo(403);
        assertThat(h.activarTotp(Map.of("code", "123456"), req).getStatusCode().value()).isEqualTo(403);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("Token que no es sesión de comprador (p. ej. ADMIN ya completo o temporal): rechazado")
    void tokenNoCompradorRechazado() {
        cuenta(true, Constants.ROL_ADMIN);
        when(jwtUtil.isSesionCompradorToken(JWT)).thenReturn(false);
        assertThat(h.iniciar(req).getStatusCode().value()).isEqualTo(403);
        assertThat(h.verificar(Map.of("code", "123456"), req).getStatusCode().value()).isEqualTo(403);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("Sin encabezado Authorization: 401")
    void sinToken() {
        cuenta(true, Constants.ROL_ADMIN);
        assertThat(h.iniciar(new MockHttpServletRequest()).getStatusCode().value()).isEqualTo(401);
    }

    @Test
    @DisplayName("Cuenta ADMIN suspendida: rechazada con el mensaje genérico, sin sesión")
    void cuentaNoActiva() {
        Usuario u = cuenta(true, Constants.ROL_ADMIN);
        u.setEstado(2);
        ResponseEntity<?> r = h.verificar(Map.of("code", "123456"), req);
        assertThat(r.getStatusCode().value()).isEqualTo(401);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("iniciar: con TOTP activo pide el código; sin TOTP pide configurar")
    void iniciarSegunTotp() {
        cuenta(true, Constants.ROL_ADMIN);
        ResponseDTO conTotp = h.iniciar(req).getBody();
        @SuppressWarnings("unchecked")
        Map<String, Object> datosConTotp = (Map<String, Object>) conTotp.getData();
        assertThat(datosConTotp).containsEntry("requires2fa", true).containsEntry("method", "TOTP");

        cuenta(false, Constants.ROL_ADMIN);
        ResponseDTO sinTotp = h.iniciar(req).getBody();
        @SuppressWarnings("unchecked")
        Map<String, Object> datosSinTotp = (Map<String, Object>) sinTotp.getData();
        assertThat(datosSinTotp).containsEntry("requiereConfigurar", true);
    }

    @Test
    @DisplayName("verificar: TOTP correcto entrega la sesión ADMIN y audita")
    void totpCorrecto() {
        Usuario u = cuenta(true, Constants.ROL_ADMIN);
        when(twoFactor.verifyCodeWithReplayProtection(u, "123456")).thenReturn(true);

        ResponseEntity<?> r = h.verificar(Map.of("code", "123456"), req);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(authSupport).buildAuthResponse(u);
        verify(audit).log2FASuccess(eq(7L), anyString(), any(), eq("ELEVAR_TOTP"));
        verify(audit).logAdminAction(eq(7L), anyString(), eq("ELEVAR_A_ADMIN_2FA"), eq("Usuario"), eq(7L));
        verify(usuarioService).resetearIntentosFallidos(eq(7L), any());
    }

    @Test
    @DisplayName("verificar: TOTP incorrecto cuenta el fallo, audita y no da sesión")
    void totpIncorrecto() {
        Usuario u = cuenta(true, Constants.ROL_ADMIN);
        when(twoFactor.verifyCodeWithReplayProtection(u, "000000")).thenReturn(false);

        ResponseEntity<?> r = h.verificar(Map.of("code", "000000"), req);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        verify(authSupport).registrarFalloCredencial(eq(7L), any());
        verify(audit).log2FAFailed(eq(7L), anyString(), any(), eq("ELEVAR_TOTP"));
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("verificar: IP bloqueada por fallos (403) no llega a evaluar el código")
    void bloqueadaPorFallos() {
        cuenta(true, Constants.ROL_ADMIN);
        when(authSupport.bloqueoPorFallos(anyLong(), any()))
            .thenReturn(ResponseEntity.status(403).body(ResponseDTO.error("bloqueada")));

        ResponseEntity<?> r = h.verificar(Map.of("code", "123456"), req);

        assertThat(r.getStatusCode().value()).isEqualTo(403);
        verify(twoFactor, never()).verifyCodeWithReplayProtection(any(), anyString());
    }

    @Test
    @DisplayName("verificar: límite por usuario+IP (429) no llega a evaluar el código")
    void limitada() {
        cuenta(true, Constants.ROL_ADMIN);
        when(authSupport.limite2faLoginUsuario(anyLong(), any()))
            .thenReturn(ResponseEntity.status(429).body(ResponseDTO.error("limite")));

        assertThat(h.verificar(Map.of("code", "123456"), req).getStatusCode().value()).isEqualTo(429);
        verify(twoFactor, never()).verifyCodeWithReplayProtection(any(), anyString());
    }

    @Test
    @DisplayName("verificar sin TOTP configurado: 400, nunca sesión")
    void verificarSinTotp() {
        cuenta(false, Constants.ROL_ADMIN);
        assertThat(h.verificar(Map.of("code", "123456"), req).getStatusCode().value()).isEqualTo(400);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("setup sin código de correo: 400 y no se genera secreto")
    void setupSinCodigoCorreo() {
        cuenta(false, Constants.ROL_ADMIN);
        assertThat(h.setupTotp(Map.of(), req).getStatusCode().value()).isEqualTo(400);
        verify(twoFactor, never()).generateSecret();
    }

    @Test
    @DisplayName("setup con código de correo incorrecto: 401, cuenta el fallo y no se genera secreto")
    void setupCodigoCorreoIncorrecto() {
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        when(otpService.verificarOtp(u, Constants.OTP_TIPO_2FA_LOGIN, "111111"))
            .thenThrow(new IllegalArgumentException("Código incorrecto. 4 intento(s) restante(s)."));

        ResponseEntity<ResponseDTO> r = h.setupTotp(Map.of("codigoCorreo", "111111"), req);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        assertThat(r.getBody().getMessage()).isEqualTo("Código incorrecto o expirado");
        verify(authSupport).registrarFalloCredencial(eq(7L), any());
        verify(twoFactor, never()).generateSecret();
        verify(usuarioService, never()).guardar(any(Usuario.class));
    }

    @Test
    @DisplayName("setup con código de correo válido: secreto PENDIENTE, el TOTP vigente no se toca")
    void setupConCodigoValido() {
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        CodigoOtp otp = new CodigoOtp();
        when(otpService.verificarOtp(u, Constants.OTP_TIPO_2FA_LOGIN, "222222")).thenReturn(otp);
        when(twoFactor.generateSecret()).thenReturn("SECRETOFICTICIO");
        when(twoFactor.encryptForStorage("SECRETOFICTICIO")).thenReturn("cifrado-fict");
        when(twoFactor.buildQrUri(anyString(), eq("SECRETOFICTICIO"))).thenReturn("otpauth://totp/x");

        ResponseEntity<ResponseDTO> r = h.setupTotp(Map.of("codigoCorreo", "222222"), req);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(u.getTwoFactorPendingSecret()).isEqualTo("cifrado-fict");
        assertThat(u.hasTotpEnabled()).isFalse();
        verify(otpService).marcarUsado(otp);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("setup y activar con TOTP ya configurado: 409 (no se puede rotar el segundo factor desde acá)")
    void yaConfigurado() {
        cuenta(true, Constants.ROL_ADMIN);
        assertThat(h.setupTotp(Map.of("codigoCorreo", "222222"), req).getStatusCode().value()).isEqualTo(409);
        assertThat(h.activarTotp(Map.of("code", "123456"), req).getStatusCode().value()).isEqualTo(409);
        assertThat(h.enviarCodigoCorreo(req).getStatusCode().value()).isEqualTo(409);
        verify(otpService, never()).enviarOtp(any(Usuario.class), anyString());
    }

    @Test
    @DisplayName("activar sin haber hecho el setup (sin secreto pendiente): 400")
    void activarSinPendiente() {
        cuenta(false, Constants.ROL_ADMIN);
        assertThat(h.activarTotp(Map.of("code", "123456"), req).getStatusCode().value()).isEqualTo(400);
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("activar con código incorrecto: 401 y TOTP sigue inactivo")
    void activarIncorrecto() {
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        u.setTwoFactorPendingSecret("cifrado-fict");
        when(twoFactor.verifyCode("cifrado-fict", "000000")).thenReturn(false);

        assertThat(h.activarTotp(Map.of("code", "000000"), req).getStatusCode().value()).isEqualTo(401);
        assertThat(u.hasTotpEnabled()).isFalse();
        verify(authSupport).registrarFalloCredencial(eq(7L), any());
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("activar con código correcto: activa TOTP, devuelve códigos de recuperación una vez y la sesión ADMIN")
    void activarCorrecto() {
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        u.setTwoFactorPendingSecret("cifrado-fict");
        when(twoFactor.verifyCode("cifrado-fict", "654321")).thenReturn(true);
        when(twoFactor.generateRecoveryCodes()).thenReturn(List.of("AAAA-1111", "BBBB-2222"));
        when(twoFactor.normalizeRecoveryCode(anyString())).thenAnswer(i -> i.getArgument(0));
        when(encoder.encode(anyString())).thenReturn("hash");
        when(twoFactor.codesToJson(any())).thenReturn("[\"hash\",\"hash\"]");

        ResponseEntity<ResponseDTO> r = h.activarTotp(Map.of("code", "654321"), req);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(u.hasTotpEnabled()).isTrue();
        assertThat(u.getTwoFactorPendingSecret()).isNull();
        assertThat(u.getTwoFactorSecret()).isEqualTo("cifrado-fict");
        Map<?, ?> data = (Map<?, ?>) r.getBody().getData();
        assertThat((List<?>) data.get("recoveryCodes")).hasSize(2);
        assertThat(data.get("auth")).isNotNull();
        verify(authSupport).buildAuthResponse(u);
    }

    @Test
    @DisplayName("enviarCodigoCorreo: fallo del envío devuelve mensaje genérico, sin filtrar la causa")
    void envioFallido() {
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        doThrow(new IllegalStateException("smtp: detalle interno")).when(otpService).enviarOtp(u, Constants.OTP_TIPO_2FA_LOGIN);

        ResponseEntity<ResponseDTO> r = h.enviarCodigoCorreo(req);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().getMessage()).doesNotContain("smtp");
    }

    @Test
    @DisplayName("Elevación exitosa y activación de TOTP mandan aviso al correo de la cuenta")
    void avisoPorCorreo() {
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        u.setTwoFactorPendingSecret("cifrado-fict");
        when(twoFactor.verifyCode("cifrado-fict", "654321")).thenReturn(true);
        when(twoFactor.generateRecoveryCodes()).thenReturn(List.of("AAAA-1111"));
        when(twoFactor.normalizeRecoveryCode(anyString())).thenAnswer(i -> i.getArgument(0));
        when(encoder.encode(anyString())).thenReturn("hash");
        when(twoFactor.codesToJson(any())).thenReturn("[]");

        assertThat(h.activarTotp(Map.of("code", "654321"), req).getStatusCode().value()).isEqualTo(200);

        // uno por activar la app y otro por la elevación
        verify(correo, org.mockito.Mockito.times(2)).send(eq("admin@ejemplo.test"), anyString(), any());
    }

    @Test
    @DisplayName("Si el aviso por correo falla, la elevación sigue adelante")
    void falloDeAvisoTolerado() {
        Usuario u = cuenta(true, Constants.ROL_ADMIN);
        when(twoFactor.verifyCodeWithReplayProtection(u, "123456")).thenReturn(true);
        doThrow(new IllegalStateException("smtp caido")).when(correo).send(anyString(), anyString(), any());

        assertThat(h.verificar(Map.of("code", "123456"), req).getStatusCode().value()).isEqualTo(200);
        verify(authSupport).buildAuthResponse(u);
    }

    @Test
    @DisplayName("Cuenta con 2FA por correo (sin app): codigo-correo, setup, activar e iniciar responden 409")
    void conOtroDosFactor409() {
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        u.addMethod(Constants.METODO_2FA_EMAIL_OTP);
        assertThat(h.iniciar(req).getStatusCode().value()).isEqualTo(409);
        assertThat(h.enviarCodigoCorreo(req).getStatusCode().value()).isEqualTo(409);
        assertThat(h.setupTotp(Map.of("codigoCorreo", "222222"), req).getStatusCode().value()).isEqualTo(409);
        assertThat(h.activarTotp(Map.of("code", "123456"), req).getStatusCode().value()).isEqualTo(409);
        verify(otpService, never()).enviarOtp(any(Usuario.class), anyString());
        verify(twoFactor, never()).generateSecret();
    }

    private void codigoDeAppValido(Usuario u) {
        u.setTwoFactorPendingSecret("cifrado-fict");
        when(twoFactor.verifyCode("cifrado-fict", "654321")).thenReturn(true);
        when(twoFactor.generateRecoveryCodes()).thenReturn(List.of("AAAA-1111"));
        when(twoFactor.normalizeRecoveryCode(anyString())).thenAnswer(i -> i.getArgument(0));
        when(encoder.encode(anyString())).thenReturn("hash");
        when(twoFactor.codesToJson(any())).thenReturn("[]");
    }

    @Test
    @DisplayName("Política encendida y solo correo: enrola la app encima, conserva el correo y corta antes de dar la sesión nueva")
    void encendidaEnrolaSobreCorreo() {
        politica.activo = true;
        ReflectionTestUtils.setField(politica, "webAuthnService", mock(com.hotclick.service.WebAuthnService.class));
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        u.addMethod(Constants.METODO_2FA_EMAIL_OTP);
        assertThat(h.iniciar(req).getBody().getData()).isEqualTo(Map.of("requiereConfigurar", true));
        assertThat(h.enviarCodigoCorreo(req).getStatusCode().value()).isEqualTo(200);
        codigoDeAppValido(u);

        assertThat(h.activarTotp(Map.of("code", "654321", "codigoCorreo", "111111"), req).getStatusCode().value()).isEqualTo(200);

        assertThat(u.hasTotpEnabled()).isTrue();
        assertThat(u.hasEmailOtpEnabled()).isTrue();
        // cortarSesiones guarda la cuenta con la app y revoca en la misma transacción.
        verify(usuarioService, never()).guardar(any(Usuario.class));
        var orden = org.mockito.Mockito.inOrder(sesiones, authSupport);
        orden.verify(sesiones).cortarSesiones(u);
        orden.verify(authSupport).buildAuthResponse(u);
    }

    @Test
    @DisplayName("H2: passkey + correo con la política encendida no puede enrolar una app desde /elevar: 409")
    void passkeyMasCorreoNoEnrolaApp() {
        politica.activo = true;
        var webAuthn = mock(com.hotclick.service.WebAuthnService.class);
        ReflectionTestUtils.setField(politica, "webAuthnService", webAuthn);
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        u.addMethod(Constants.METODO_2FA_EMAIL_OTP);
        when(webAuthn.tieneCredenciales(u.getCorreo())).thenReturn(true);
        assertThat(h.setupTotp(Map.of("codigoCorreo", "222222"), req).getStatusCode().value()).isEqualTo(409);
        assertThat(h.activarTotp(Map.of("code", "654321"), req).getStatusCode().value()).isEqualTo(409);
    }

    private com.hotclick.service.WebAuthnService conWebAuthn() {
        var webAuthn = mock(com.hotclick.service.WebAuthnService.class);
        ReflectionTestUtils.setField(politica, "webAuthnService", webAuthn);
        return webAuthn;
    }

    @Test
    @DisplayName("R1: ADMIN con solo passkey y la política encendida: ningún paso de /elevar enrola una app (409)")
    void soloPasskeyNoEnrolaApp() {
        politica.activo = true;
        var webAuthn = conWebAuthn();
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        codigoDeAppValido(u);
        when(webAuthn.tieneCredenciales(u.getCorreo())).thenReturn(true);

        ResponseEntity<ResponseDTO> inicio = h.iniciar(req);
        assertThat(inicio.getStatusCode().value()).isEqualTo(409);
        assertThat(inicio.getBody().getMessage()).isEqualTo(AuthElevarAdminHandler.MSG_PASSKEY);
        assertThat(h.enviarCodigoCorreo(req).getStatusCode().value()).isEqualTo(409);
        assertThat(h.setupTotp(Map.of("codigoCorreo", "222222"), req).getStatusCode().value()).isEqualTo(409);
        assertThat(h.activarTotp(Map.of("code", "654321"), req).getStatusCode().value()).isEqualTo(409);
        assertThat(u.hasTotpEnabled()).isFalse();
        verify(otpService, never()).enviarOtp(any(Usuario.class), anyString());
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("R1: con passkey y app, «Entrar como administrador» sigue pidiendo el código de la app")
    void passkeyYAppPideCodigo() {
        politica.activo = true;
        var webAuthn = conWebAuthn();
        Usuario u = cuenta(true, Constants.ROL_ADMIN);
        when(webAuthn.tieneCredenciales(u.getCorreo())).thenReturn(true);
        assertThat(h.iniciar(req).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("R1 apagada: la cuenta con solo passkey sigue igual que hoy y no se consulta la passkey")
    void soloPasskeyApagadaSigueIgual() {
        var webAuthn = conWebAuthn();
        cuenta(false, Constants.ROL_ADMIN);
        assertThat(h.iniciar(req).getBody().getData()).isEqualTo(Map.of("requiereConfigurar", true));
        org.mockito.Mockito.verifyNoInteractions(webAuthn);
    }

    @Test
    @DisplayName("H6: si falla la sesión nueva tras activar, encendida devuelve igual los códigos; apagada sigue el 500")
    void falloDeSesionNoPierdeCodigos() {
        when(authSupport.buildAuthResponse(any(Usuario.class))).thenThrow(new IllegalStateException("bd"));
        codigoDeAppValido(cuenta(false, Constants.ROL_ADMIN));
        assertThat(h.activarTotp(Map.of("code", "654321"), req).getStatusCode().value()).isEqualTo(500);

        politica.activo = true;
        conWebAuthn();
        codigoDeAppValido(cuenta(false, Constants.ROL_ADMIN));
        ResponseEntity<ResponseDTO> r = h.activarTotp(Map.of("code", "654321", "codigoCorreo", "111111"), req);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody().getData()).isEqualTo(Map.of("recoveryCodes", List.of("AAAA-1111")));
    }

    @Test
    @DisplayName("Política apagada: activar la app no corta otras sesiones")
    void apagadaNoCortaSesiones() {
        codigoDeAppValido(cuenta(false, Constants.ROL_ADMIN));
        assertThat(h.activarTotp(Map.of("code", "654321"), req).getStatusCode().value()).isEqualTo(200);
        org.mockito.Mockito.verifyNoInteractions(sesiones);
    }

    @Test
    @DisplayName("El código de activación queda marcado como usado: se rechaza como replay en /verificar")
    void replayDelCodigoDeActivacion() {
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        u.setTwoFactorPendingSecret("cifrado-fict");
        when(twoFactor.verifyCode("cifrado-fict", "654321")).thenReturn(true);
        when(twoFactor.generateRecoveryCodes()).thenReturn(List.of("AAAA-1111"));
        when(twoFactor.normalizeRecoveryCode(anyString())).thenAnswer(i -> i.getArgument(0));
        when(encoder.encode(anyString())).thenReturn("hash");
        when(twoFactor.codesToJson(any())).thenReturn("[]");

        h.activarTotp(Map.of("code", "654321"), req);

        assertThat(u.getTotpLastUsedOtp()).isEqualTo("654321");
        assertThat(u.getTotpLastUsedAt()).isNotNull();
    }

    @Test
    @DisplayName("El código de activación escrito con espacios se guarda sin ellos, para que /verificar lo rechace como replay")
    void codigoDeActivacionConEspaciosSeGuardaNormalizado() {
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        codigoDeAppValido(u);

        ResponseEntity<ResponseDTO> r = h.activarTotp(Map.of("code", " 654 321 "), req);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(twoFactor).verifyCode("cifrado-fict", "654321");
        assertThat(u.getTotpLastUsedOtp()).isEqualTo("654321");
    }

    @Test
    @DisplayName("activar: los códigos van en el mismo reclamo y, si falla el guardado, todo se revierte")
    void falloAlGuardarRevierteLaActivacion() {
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        TransactionStatus estado = mock(TransactionStatus.class);
        when(tx.getTransaction(any())).thenReturn(estado);
        ReflectionTestUtils.setField(h, "txManager", tx);
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        codigoDeAppValido(u);
        doThrow(new IllegalStateException("base caída")).when(usuarioService).guardar(u);

        assertThat(h.activarTotp(Map.of("code", "654321"), req).getStatusCode().value()).isEqualTo(500);

        verify(twoFactor).reclamarTotpPendiente(u, "654321", "[]");
        verify(tx).rollback(estado);
        verify(tx, never()).commit(any());
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    // ── A1: con la política encendida, ningún secreto pendiente se activa sin el código del correo ──

    private Usuario conSecretoPendiente() {
        politica.activo = true;
        conWebAuthn();
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        u.setTwoFactorPendingSecret("cifrado-fict");
        codigoDeAppValido(u);
        return u;
    }

    @Test
    @DisplayName("A1: encendida, activar sin código del correo se rechaza (secreto de /2fa/setup o creado con la política apagada)")
    void a1ActivarSinCodigoCorreoSeRechaza() {
        Usuario u = conSecretoPendiente();

        ResponseEntity<ResponseDTO> r = h.activarTotp(Map.of("code", "654321"), req);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().getData()).isEqualTo(Map.of("requiereCodigoCorreo", true));
        assertThat(u.hasTotpEnabled()).isFalse();
        assertThat(u.getTwoFactorPendingSecret()).isEqualTo("cifrado-fict");
        verify(sesiones, never()).cortarSesiones(any(Usuario.class));
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("A1: encendida, activar con un código de correo incorrecto: 401, app sin activar y se pide uno nuevo")
    void a1ActivarConCodigoCorreoMalo() {
        Usuario u = conSecretoPendiente();
        when(otpService.verificarOtp(u, Constants.OTP_TIPO_2FA_LOGIN, "000000")).thenThrow(new IllegalArgumentException("Código incorrecto"));

        ResponseEntity<ResponseDTO> r = h.activarTotp(Map.of("code", "654321", "codigoCorreo", "000000"), req);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        assertThat(r.getBody().getData()).isEqualTo(Map.of("requiereCodigoCorreo", true));
        assertThat(u.hasTotpEnabled()).isFalse();
        verify(authSupport).registrarFalloCredencial(eq(7L), any());
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("A1: encendida, con el código del correo válido activa la app y lo gasta una sola vez, después del código de la app")
    void a1ActivarCanjeaElCodigoCorreo() {
        Usuario u = conSecretoPendiente();
        CodigoOtp otp = new CodigoOtp();
        when(otpService.verificarOtp(u, Constants.OTP_TIPO_2FA_LOGIN, "111111")).thenReturn(otp);

        assertThat(h.activarTotp(Map.of("code", "654321", "codigoCorreo", "111111"), req).getStatusCode().value()).isEqualTo(200);

        assertThat(u.hasTotpEnabled()).isTrue();
        verify(otpService).marcarUsado(otp);
    }

    @Test
    @DisplayName("A1: un código de app errado no gasta el código del correo")
    void a1CodigoAppMaloNoGastaElCorreo() {
        Usuario u = conSecretoPendiente();
        when(twoFactor.verifyCode("cifrado-fict", "000000")).thenReturn(false);

        assertThat(h.activarTotp(Map.of("code", "000000", "codigoCorreo", "111111"), req).getStatusCode().value()).isEqualTo(401);

        verify(otpService, never()).verificarOtp(any(Usuario.class), anyString(), anyString());
        assertThat(u.hasTotpEnabled()).isFalse();
    }

    @Test
    @DisplayName("A1: encendida, /elevar/totp/setup verifica el código del correo sin gastarlo; apagada lo gasta como hoy")
    void a1SetupNoGastaElCodigoConPoliticaEncendida() {
        politica.activo = true;
        conWebAuthn();
        Usuario u = cuenta(false, Constants.ROL_ADMIN);
        CodigoOtp otp = new CodigoOtp();
        when(otpService.verificarOtp(u, Constants.OTP_TIPO_2FA_LOGIN, "222222")).thenReturn(otp);
        when(twoFactor.generateSecret()).thenReturn("SECRETOFICTICIO");
        when(twoFactor.encryptForStorage("SECRETOFICTICIO")).thenReturn("cifrado-fict");
        when(twoFactor.buildQrUri(anyString(), eq("SECRETOFICTICIO"))).thenReturn("otpauth://totp/x");

        assertThat(h.setupTotp(Map.of("codigoCorreo", "222222"), req).getStatusCode().value()).isEqualTo(200);

        verify(otpService, never()).marcarUsado(any(CodigoOtp.class));
    }

    // ── Código de recuperación: se gasta con un solo UPDATE condicional (CONC-03) ──

    private Usuario cuentaConCodigosDeRecuperacion() {
        Usuario u = cuenta(true, Constants.ROL_ADMIN);
        u.setRecoveryCodes("[\"h1\",\"h2\"]");
        when(twoFactor.normalizeRecoveryCode("AAAAA-11111")).thenReturn("AAAAA11111");
        when(twoFactor.jsonToCodes("[\"h1\",\"h2\"]")).thenReturn(List.of("h1", "h2"));
        when(encoder.matches("AAAAA11111", "h1")).thenReturn(false);
        when(encoder.matches("AAAAA11111", "h2")).thenReturn(true);
        return u;
    }

    @Test
    @DisplayName("verificar con código de recuperación: lo gasta con consumeRecoveryCode (sin guardar la cuenta entera) y da la sesión")
    void recuperacionCorrecta() {
        Usuario u = cuentaConCodigosDeRecuperacion();
        when(twoFactor.consumeRecoveryCode(u, List.of("h1"))).thenReturn(true);

        ResponseEntity<?> r = h.verificar(Map.of("recoveryCode", "AAAAA-11111"), req);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        verify(twoFactor).consumeRecoveryCode(u, List.of("h1"));
        verify(usuarioService, never()).guardar(any(Usuario.class));
        verify(audit).log2FASuccess(eq(7L), anyString(), any(), eq("ELEVAR_RECUPERACION"));
    }

    @Test
    @DisplayName("verificar con código de recuperación que otra petición ya gastó: el mismo 401 de un código inválido, sin sesión")
    void recuperacionYaGastada() {
        Usuario u = cuentaConCodigosDeRecuperacion();
        when(twoFactor.consumeRecoveryCode(u, List.of("h1"))).thenReturn(false);

        ResponseEntity<?> r = h.verificar(Map.of("recoveryCode", "AAAAA-11111"), req);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        assertThat(((ResponseDTO) r.getBody()).getMessage()).isEqualTo(AuthElevarAdminHandler.MSG_CODIGO);
        verify(authSupport).registrarFalloCredencial(eq(7L), any());
        verify(audit).log2FAFailed(eq(7L), anyString(), any(), eq("ELEVAR_RECUPERACION"));
        verify(authSupport, never()).buildAuthResponse(any(Usuario.class));
    }

    @Test
    @DisplayName("verificar con código de recuperación que no coincide con ninguno: 401 y no intenta gastar nada")
    void recuperacionInexistente() {
        Usuario u = cuentaConCodigosDeRecuperacion();
        when(twoFactor.normalizeRecoveryCode("ZZZZZ-00000")).thenReturn("ZZZZZ00000");

        ResponseEntity<?> r = h.verificar(Map.of("recoveryCode", "ZZZZZ-00000"), req);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        verify(twoFactor, never()).consumeRecoveryCode(any(), any());
        verify(authSupport).registrarFalloCredencial(eq(7L), any());
    }
}
