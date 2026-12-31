package com.hotclick.service.auth;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.hotclick.dto.AuthResponse;
import com.hotclick.dto.RegistroEmpresaDTO;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Usuario;
import com.hotclick.service.EmprendedorRegistroService;
import com.hotclick.service.OtpService;
import com.hotclick.service.SecurityAuditService;
import com.hotclick.service.TurnstileService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** BAJO: registro de empresa no deja el correo completo en el log del fallo de OTP. Datos ficticios. */
@DisplayName("[BAJO] AuthRegistroEmpresaHandler enmascara el correo en el log del OTP")
class AuthRegistroEmpresaOtpLogEnmascaradoTest {

    private static final String CORREO = "juan.ficticio@dominio.com";
    private ListAppender<ILoggingEvent> appender;
    private Logger logger;
    private AuthRegistroEmpresaHandler handler;
    private OtpService otpService;

    @BeforeEach
    void preparar() {
        logger = (Logger) LoggerFactory.getLogger(AuthRegistroEmpresaHandler.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        handler = new AuthRegistroEmpresaHandler();

        Usuario emprendedor = new Usuario();
        emprendedor.setCorreo(CORREO);

        EmprendedorRegistroService registroService = mock(EmprendedorRegistroService.class);
        when(registroService.registrar(any(RegistroEmpresaDTO.class))).thenReturn(emprendedor);

        otpService = mock(OtpService.class);
        doThrow(new RuntimeException("fallo simulado")).when(otpService).enviarOtp(any(Usuario.class), anyString());

        TurnstileService turnstileService = mock(TurnstileService.class);
        when(turnstileService.verify(anyString(), anyString())).thenReturn(true);

        SecurityAuditService securityAuditService = mock(SecurityAuditService.class);
        when(securityAuditService.getIp(any(HttpServletRequest.class))).thenReturn("192.0.2.1");

        AuthSupport authSupport = mock(AuthSupport.class);
        when(authSupport.buildAuthResponse(any(Usuario.class))).thenReturn(new AuthResponse());

        ReflectionTestUtils.setField(handler, "emprendedorRegistroService", registroService);
        ReflectionTestUtils.setField(handler, "otpService", otpService);
        ReflectionTestUtils.setField(handler, "turnstileService", turnstileService);
        ReflectionTestUtils.setField(handler, "securityAuditService", securityAuditService);
        ReflectionTestUtils.setField(handler, "authSupport", authSupport);
    }

    @AfterEach
    void quitar() { logger.detachAppender(appender); }

    private String logs() {
        return appender.list.stream().map(ILoggingEvent::getFormattedMessage).collect(Collectors.joining("\n"));
    }

    @Test
    @DisplayName("Fallo al enviar OTP: solo el correo enmascarado y el cliente recibe un mensaje genérico")
    void otpFallidoEnmascaraCorreo() {
        RegistroEmpresaDTO dto = new RegistroEmpresaDTO();
        dto.setTurnstileToken("token-ficticio");
        dto.setDeclaraMayoriaEdad(true);

        ResponseEntity<ResponseDTO> resp = handler.registroEmpresa(dto, mock(HttpServletRequest.class));

        assertThat(logs()).contains("Error al enviar OTP a j***@dominio.com")
            .doesNotContain(CORREO)
            .doesNotContain("juan.ficticio");
        assertThat(resp.getBody().getData()).isInstanceOf(java.util.Map.class)
            .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
            .containsEntry("otpError", AuthRegistroEmpresaHandler.MSG_OTP_NO_ENVIADO);
    }
}
