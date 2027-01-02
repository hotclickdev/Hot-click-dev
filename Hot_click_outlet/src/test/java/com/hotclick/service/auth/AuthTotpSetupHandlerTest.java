package com.hotclick.service.auth;

import com.hotclick.dto.AuthResponse;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.CodigoOtp;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.JwtUtil;
import com.hotclick.service.OtpService;
import com.hotclick.service.TotpSecretEncryptionService;
import com.hotclick.service.ResendEmailService;
import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.SesionesUsuarioService;
import com.hotclick.service.TwoFactorService;
import com.hotclick.service.UsuarioService;
import com.hotclick.service.email.EmailLayoutHelper;
import com.hotclick.utils.Constants;
import dev.samstevens.totp.code.DefaultCodeGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Activación de la app (TOTP): el código con el que se activa queda marcado como usado para bloquear su reuso. */
@DisplayName("AuthTotpSetupHandler — activar 2FA marca el código usado")
class AuthTotpSetupHandlerTest {

    private static final String CLAVE = "clave-ficticia";
    private static final String CODIGO = "123456";
    private static final String CODIGO_CON_ESPACIOS = " 123 456 ";
    private static final String CODIGO_CORREO = "222222";
    /** Secreto Base32 real: con el TwoFactorService real el código de prueba sale de acá. */
    private static final String SECRETO_APP = "JBSWY3DPEHPK3PXP";

    private UsuarioService usuarioService;
    private TwoFactorService twoFactor;
    private PasswordEncoder encoder;
    private AuthSupport authSupport;
    private SesionesUsuarioService sesiones;
    private OtpService otpService;
    private AdminDosPasosPolicy politica;
    private AuthTotpSetupHandler setup;
    private final MockHttpServletRequest req = new MockHttpServletRequest();
    private final AuthResponse sesion = new AuthResponse();

    @BeforeEach
    void preparar() {
        usuarioService = mock(UsuarioService.class);
        twoFactor = mock(TwoFactorService.class);
        encoder = mock(PasswordEncoder.class);
        authSupport = mock(AuthSupport.class);
        sesiones = mock(SesionesUsuarioService.class);
        otpService = mock(OtpService.class);
        politica = new AdminDosPasosPolicy();
        politica.activo = false;

        setup = new AuthTotpSetupHandler();
        ReflectionTestUtils.setField(setup, "usuarioService", usuarioService);
        ReflectionTestUtils.setField(setup, "twoFactorService", twoFactor);
        ReflectionTestUtils.setField(setup, "passwordEncoder", encoder);
        ReflectionTestUtils.setField(setup, "authSupport", authSupport);
        ReflectionTestUtils.setField(setup, "adminDosPasosPolicy", politica);
        ReflectionTestUtils.setField(setup, "sesionesUsuarioService", sesiones);
        ReflectionTestUtils.setField(setup, "otpService", otpService);
        ReflectionTestUtils.setField(setup, "securityAuditService", mock(SecurityAuditService.class));
        ReflectionTestUtils.setField(setup, "resendEmailService", mock(ResendEmailService.class));
        ReflectionTestUtils.setField(setup, "layout", mock(EmailLayoutHelper.class));

        when(encoder.matches(CLAVE, "hash-fict")).thenReturn(true);
        when(twoFactor.verifyCode(anyString(), anyString())).thenReturn(true);
        when(twoFactor.reclamarTotpPendiente(any(Usuario.class), anyString(), any())).thenReturn(true);
        when(twoFactor.generateRecoveryCodes()).thenReturn(List.of("AAAA-1111"));
        when(twoFactor.codesToJson(any())).thenReturn("[\"hash\"]");
        when(otpService.verificarOtp(any(), anyString(), eq(CODIGO_CORREO))).thenReturn(new CodigoOtp());
        when(authSupport.buildAuthResponse(any(Usuario.class))).thenReturn(sesion);
    }

    private Usuario cuenta(String nombreRol, String... metodos) throws Exception {
        Usuario u = new Usuario();
        u.setId(7L);
        u.setCorreo("usuario@ejemplo.test");
        u.setContrasenaHash("hash-fict");
        u.setEstado(1);
        Rol rol = new Rol();
        rol.setNombreRol(nombreRol);
        u.setRoles(List.of(rol));
        for (String m : metodos) u.addMethod(m);
        when(authSupport.usuarioFromRequest(any())).thenReturn(u);
        when(usuarioService.buscarPorIdConRoles(7L)).thenReturn(Optional.of(u));
        return u;
    }

    private ResponseEntity<ResponseDTO> activar(Usuario u, String codigo) {
        u.setTwoFactorPendingSecret("pendiente-fict");
        return setup.activate2FA(Map.of("code", codigo, "contrasena", CLAVE), req);
    }

    @Test
    @DisplayName("activar la app guarda el código normalizado y la hora como último usado (usuario estándar)")
    void activarGuardaCodigoUsado() throws Exception {
        Usuario u = cuenta(Constants.ROL_EMPRENDEDOR);

        ResponseEntity<ResponseDTO> r = activar(u, CODIGO_CON_ESPACIOS);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(u.getTotpLastUsedOtp()).isEqualTo(CODIGO);
        assertThat(u.getTotpLastUsedAt()).isNotNull();
        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
        assertThat(u.getTotpLastUsedAt()).isAfter(ahora.minusSeconds(5));
        assertThat(u.getTotpLastUsedAt()).isBefore(ahora.plusSeconds(5));
        // El reclamo ya guardó: guardar la copia leída al inicio podría revivir un código gastado.
        verify(usuarioService, never()).guardar(any(Usuario.class));
    }

    @Test
    @DisplayName("si no se regeneran códigos, el reclamo va con null y la lista de la fila no se reescribe")
    void sinCodigosNuevosElReclamoNoLlevaLaListaLeida() throws Exception {
        Usuario u = cuenta(Constants.ROL_EMPRENDEDOR);
        u.setRecoveryCodes("[\"hash-leido\"]");

        assertThat(activar(u, CODIGO).getStatusCode().value()).isEqualTo(200);

        verify(twoFactor).reclamarTotpPendiente(u, CODIGO, null);
        verify(usuarioService, never()).guardar(any(Usuario.class));
    }

    @Test
    @DisplayName("el código con el que se activó no sirve de nuevo para quitar la app: 401 de credenciales")
    void codigoUsadoRechazaReutilizacionEnDisable() throws Exception {
        politica.activo = false;
        Usuario u = cuenta(Constants.ROL_EMPRENDEDOR, Constants.METODO_2FA_TOTP);
        u.setRecoveryCodes("[\"hash-viejo\"]");
        // TwoFactorService real: el rechazo nace de los totpLastUsed* que activar guardó, no de un stub del mock.
        TwoFactorService real = new TwoFactorService();
        ReflectionTestUtils.setField(real, "encryptionService",
            new TotpSecretEncryptionService(mock(Environment.class)));
        // Emula el UPDATE condicional de UsuarioRepository.consumirCodigoTotp sobre la fila de esta cuenta.
        UsuarioRepository repo = mock(UsuarioRepository.class);
        when(repo.consumirCodigoTotp(any(), anyString(), any(), any())).thenAnswer(inv -> {
            String code = inv.getArgument(1);
            LocalDateTime limite = inv.getArgument(3);
            boolean nuevo = u.getTotpLastUsedOtp() == null || !u.getTotpLastUsedOtp().equals(code)
                || u.getTotpLastUsedAt() == null || !u.getTotpLastUsedAt().isAfter(limite);
            if (nuevo) {
                u.setTotpLastUsedOtp(code);
                u.setTotpLastUsedAt(inv.getArgument(2));
            }
            return nuevo ? 1 : 0;
        });
        // Emula el UPDATE condicional de UsuarioRepository.activarTotpPendiente: el reclamo atómico del pendiente.
        when(repo.activarTotpPendiente(any(), any(), any(), any(), any(), any())).thenAnswer(inv -> {
            u.setTwoFactorSecret(inv.getArgument(1));
            u.setTwoFactorPendingSecret(null);
            u.setTwoFactorEnabled(true);
            u.setTwoFactorMethods(inv.getArgument(2));
            u.setRecoveryCodes(inv.getArgument(3));
            u.setTotpLastUsedOtp(inv.getArgument(4));
            u.setTotpLastUsedAt(inv.getArgument(5));
            return 1;
        });
        ReflectionTestUtils.setField(real, "usuarioRepository", repo);
        ReflectionTestUtils.setField(setup, "twoFactorService", real);

        u.setTwoFactorPendingSecret(SECRETO_APP);
        String codigo = new DefaultCodeGenerator().generate(SECRETO_APP,
            Math.floorDiv(System.currentTimeMillis() / 1000, 30));
        assertThat(setup.activate2FA(Map.of("code", codigo, "contrasena", CLAVE), req)
            .getStatusCode().value()).isEqualTo(200);
        assertThat(u.getTotpLastUsedOtp()).isEqualTo(codigo);
        assertThat(u.hasTotpEnabled()).isTrue();
        clearInvocations(usuarioService);

        ResponseEntity<ResponseDTO> r = setup.disable2FA(Map.of("contrasena", CLAVE, "code", codigo), req);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        assertThat(r.getBody().getMessage()).isEqualTo(AuthTotpSetupHandler.MSG_DISABLE_CREDENCIALES);
        assertThat(u.hasTotpEnabled()).isTrue();
        verify(usuarioService, never()).guardar(any(Usuario.class));
    }

    @Test
    @DisplayName("código de app inválido al activar: registra fallo de credencial y devuelve 400")
    void codigoInvalidoRegistraFalloCredencial() throws Exception {
        Usuario u = cuenta(Constants.ROL_EMPRENDEDOR);
        when(twoFactor.verifyCode(anyString(), eq("000000"))).thenReturn(false);

        ResponseEntity<ResponseDTO> r = activar(u, "000000");

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().getMessage()).isEqualTo("Código incorrecto o expirado");
        verify(authSupport).registrarFalloCredencial(u.getId(), req);
        verify(usuarioService, never()).guardar(any(Usuario.class));
    }

    @Test
    @DisplayName("con la lista de códigos de recuperación agotada se generan nuevos al activar")
    void codigosAgotadosSeRegeneran() throws Exception {
        Usuario u = cuenta(Constants.ROL_ADMIN);
        u.setRecoveryCodes("[]");
        u.setTwoFactorPendingSecret("pendiente-fict");

        ResponseEntity<ResponseDTO> r = setup.activate2FA(Map.of("code", CODIGO, "contrasena", CLAVE), req);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(((Map<?, ?>) r.getBody().getData()).containsKey("recoveryCodes")).isTrue();
    }

    @Test
    @DisplayName("si el corte de sesiones falla, la activación se revierte entera")
    void falloAlCortarSesionesRevierte() throws Exception {
        politica.activo = true;
        Usuario u = cuenta(Constants.ROL_ADMIN);
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        TransactionStatus estado = mock(TransactionStatus.class);
        when(tx.getTransaction(any())).thenReturn(estado);
        ReflectionTestUtils.setField(setup, "txManager", tx);
        doThrow(new IllegalStateException("base caída")).when(sesiones).cortarSesiones(any(Usuario.class));

        u.setTwoFactorPendingSecret("pendiente-fict");
        ResponseEntity<ResponseDTO> r = setup.activate2FA(
            Map.of("code", CODIGO, "contrasena", CLAVE, "codigoCorreo", CODIGO_CORREO), req);

        assertThat(r.getStatusCode().value()).isEqualTo(500);
        verify(tx).rollback(estado);
        verify(tx, never()).commit(any());
    }

    @Test
    @DisplayName("primera app de un ADMIN: también queda poblado el último código usado")
    void primeraAppAdminTambienGuardaCodigo() throws Exception {
        politica.activo = true;
        Usuario u = cuenta(Constants.ROL_ADMIN);
        doAnswer(i -> {
            Usuario guardada = i.getArgument(0);
            assertThat(guardada.getTotpLastUsedOtp()).isEqualTo(CODIGO);
            assertThat(guardada.getTotpLastUsedAt()).isNotNull();
            return null;
        }).when(sesiones).cortarSesiones(any(Usuario.class));

        u.setTwoFactorPendingSecret("pendiente-fict");
        ResponseEntity<ResponseDTO> r = setup.activate2FA(
            Map.of("code", CODIGO, "contrasena", CLAVE, "codigoCorreo", CODIGO_CORREO), req);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(u.getTotpLastUsedOtp()).isEqualTo(CODIGO);
        assertThat(u.getTotpLastUsedAt()).isNotNull();
    }
}
