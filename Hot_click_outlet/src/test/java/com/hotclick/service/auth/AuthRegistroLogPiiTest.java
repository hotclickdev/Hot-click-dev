package com.hotclick.service.auth;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.hotclick.controller.SelfCheckoutController;
import com.hotclick.dto.AuthResponse;
import com.hotclick.dto.RegistroEmpresaDTO;
import com.hotclick.dto.UpgradeEmprendedorDTO;
import com.hotclick.model.Usuario;
import com.hotclick.service.EmprendedorRegistroService;
import com.hotclick.service.OtpService;
import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.SelfCheckoutService;
import com.hotclick.service.TurnstileService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Los errores de alta y de autoservicio no vuelcan correo, teléfono ni cédula al log del servidor. */
@DisplayName("Alta de negocio y autoservicio: sin datos personales en el log")
class AuthRegistroLogPiiTest {

    static final String CORREO = "pii.alta@example.test";
    static final String TELEFONO = "88997766";
    static final String CEDULA = "112345678";

    /** Lo que Postgres mete en el mensaje de una violación de constraint. */
    static DataIntegrityViolationException fallaDeBase() {
        return new DataIntegrityViolationException("could not execute statement", new RuntimeException(
            "ERROR: check constraint\n  Detail: Failing row contains (7, " + CEDULA + ", " + CORREO + ", " + TELEFONO + ")"));
    }

    private static void sinDatosPersonales(Class<?> clase, Runnable accion) {
        Logger logger = (Logger) LoggerFactory.getLogger(clase);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            accion.run();
        } finally {
            logger.detachAppender(appender);
        }
        assertThat(appender.list).isNotEmpty();
        for (ILoggingEvent ev : appender.list) {
            StringBuilder todo = new StringBuilder(ev.getFormattedMessage());
            for (var t = ev.getThrowableProxy(); t != null; t = t.getCause()) todo.append(' ').append(t.getMessage());
            assertThat(todo.toString()).doesNotContain(CORREO).doesNotContain(TELEFONO).doesNotContain(CEDULA);
        }
    }

    private static Usuario usuario() {
        Usuario u = new Usuario();
        u.setId(7L);
        u.setCorreo(CORREO);
        return u;
    }

    private static AuthRegistroEmpresaHandler handlerDeAlta(EmprendedorRegistroService registro, OtpService otp) {
        AuthRegistroEmpresaHandler handler = new AuthRegistroEmpresaHandler();
        TurnstileService turnstile = mock(TurnstileService.class);
        when(turnstile.verify(any(), any())).thenReturn(true);
        AuthSupport support = mock(AuthSupport.class);
        when(support.buildAuthResponse(any(Usuario.class))).thenReturn(new AuthResponse());
        ReflectionTestUtils.setField(handler, "turnstileService", turnstile);
        ReflectionTestUtils.setField(handler, "securityAuditService", mock(SecurityAuditService.class));
        ReflectionTestUtils.setField(handler, "emprendedorRegistroService", registro);
        ReflectionTestUtils.setField(handler, "otpService", otp);
        ReflectionTestUtils.setField(handler, "authSupport", support);
        return handler;
    }

    private static RegistroEmpresaDTO dtoDeAlta() {
        RegistroEmpresaDTO dto = new RegistroEmpresaDTO();
        ReflectionTestUtils.setField(dto, "declaraMayoriaEdad", true);
        return dto;
    }

    @Test
    @DisplayName("registro-empresa: si el código no se puede enviar, el correo no queda completo en el log")
    void otpFallido() {
        EmprendedorRegistroService registro = mock(EmprendedorRegistroService.class);
        when(registro.registrar(any())).thenReturn(usuario());
        OtpService otp = mock(OtpService.class);
        doThrow(new IllegalStateException("el proveedor rechazó " + CORREO)).when(otp).enviarOtp(any(), any());

        var res = handlerDeAlta(registro, otp).registroEmpresa(dtoDeAlta(), new MockHttpServletRequest());
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) res.getBody().getData();
        assertThat(data).containsEntry("otpEnviado", false);
        assertThat(data).containsEntry("otpError", AuthRegistroEmpresaHandler.MSG_OTP_NO_ENVIADO);
        assertThat(String.valueOf(data.get("otpError"))).doesNotContain(CORREO);

        EmprendedorRegistroService registroLog = mock(EmprendedorRegistroService.class);
        when(registroLog.registrar(any())).thenReturn(usuario());
        OtpService otpLog = mock(OtpService.class);
        doThrow(new IllegalStateException("el proveedor rechazó " + CORREO)).when(otpLog).enviarOtp(any(), any());
        sinDatosPersonales(AuthRegistroEmpresaHandler.class,
            () -> handlerDeAlta(registroLog, otpLog).registroEmpresa(dtoDeAlta(), new MockHttpServletRequest()));
    }

    @Test
    @DisplayName("registro-empresa: un error de base no vuelca la fila")
    void altaFallida() {
        EmprendedorRegistroService registro = mock(EmprendedorRegistroService.class);
        when(registro.registrar(any())).thenThrow(fallaDeBase());

        sinDatosPersonales(AuthRegistroEmpresaHandler.class,
            () -> handlerDeAlta(registro, mock(OtpService.class)).registroEmpresa(dtoDeAlta(), new MockHttpServletRequest()));
    }

    @Test
    @DisplayName("reenviar-codigo-negocio y upgrade-emprendedor: tampoco")
    void reenvioYUpgrade() {
        AuthRegistrationService servicio = new AuthRegistrationService();
        AuthSupport support = mock(AuthSupport.class);
        when(support.usuarioFromRequest(any())).thenReturn(usuario());
        OtpService otp = mock(OtpService.class);
        doThrow(fallaDeBase()).when(otp).enviarOtp(any(), any());
        EmprendedorRegistroService registro = mock(EmprendedorRegistroService.class, invocation -> {
            throw fallaDeBase();
        });
        ReflectionTestUtils.setField(servicio, "authSupport", support);
        ReflectionTestUtils.setField(servicio, "otpService", otp);
        ReflectionTestUtils.setField(servicio, "emprendedorRegistroService", registro);
        ReflectionTestUtils.setField(servicio, "adminDosPasosPolicy", mock(AdminDosPasosPolicy.class));

        sinDatosPersonales(AuthRegistrationService.class,
            () -> servicio.reenviarCodigoNegocio(new MockHttpServletRequest()));
        sinDatosPersonales(AuthRegistrationService.class,
            () -> servicio.upgradeEmprendedor(new UpgradeEmprendedorDTO(), new MockHttpServletRequest(), new MockHttpServletResponse()));
    }

    @Test
    @DisplayName("nuevo-negocio: tampoco")
    void nuevoNegocio() {
        AuthNuevoNegocioHandler handler = new AuthNuevoNegocioHandler();
        AuthSupport support = mock(AuthSupport.class);
        when(support.usuarioFromRequest(any())).thenThrow(fallaDeBase());
        ReflectionTestUtils.setField(handler, "authSupport", support);

        sinDatosPersonales(AuthNuevoNegocioHandler.class,
            () -> handler.nuevoNegocio(dtoDeAlta(), new MockHttpServletRequest(), new MockHttpServletResponse()));
    }

    @Test
    @DisplayName("autoservicio por QR: el teléfono del cliente no llega al log")
    void autoservicio() {
        SelfCheckoutService servicio = mock(SelfCheckoutService.class);
        when(servicio.crearPedido(any(), any(), any(), any(), any())).thenThrow(fallaDeBase());

        sinDatosPersonales(SelfCheckoutController.class, () -> new SelfCheckoutController(servicio)
            .crearPedido("token-mesa-1234", Map.of("clienteTel", TELEFONO, "items", List.of(Map.of("productoId", 1, "cantidad", 1)))));
    }
}
