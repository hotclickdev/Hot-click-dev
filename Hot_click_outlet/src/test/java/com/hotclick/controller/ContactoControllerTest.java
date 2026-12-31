package com.hotclick.controller;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.hotclick.service.ResendEmailService;
import com.hotclick.service.TextModerationService;
import com.hotclick.service.TurnstileFormGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("[NEGOCIO] /api/contacto: asunto legible, campos nulos y registro sin datos personales")
class ContactoControllerTest {

    private ContactoController controller;
    private ResendEmailService emailService;
    private TurnstileFormGuard guard;
    private TextModerationService moderation;
    private ListAppender<ILoggingEvent> logs;

    @BeforeEach
    void setUp() {
        controller = new ContactoController();
        emailService = mock(ResendEmailService.class);
        guard = mock(TurnstileFormGuard.class);
        moderation = mock(TextModerationService.class);
        when(guard.verificado(anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(true);
        when(moderation.moderar(anyString(), anyString()))
            .thenReturn(new TextModerationService.ModerationResult(true, null));
        ReflectionTestUtils.setField(controller, "resendEmailService", emailService);
        ReflectionTestUtils.setField(controller, "turnstileFormGuard", guard);
        ReflectionTestUtils.setField(controller, "textModerationService", moderation);
        ReflectionTestUtils.setField(controller, "fromEmail", "hola@hotclick.example");

        Logger logger = (Logger) LoggerFactory.getLogger(ContactoController.class);
        logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
    }

    private static Map<String, String> cuerpoValido() {
        Map<String, String> body = new HashMap<>();
        body.put("nombre", "José & Ana");
        body.put("correo", "jose@example.com");
        body.put("mensaje", "Hola, tengo una consulta");
        body.put("turnstileToken", "tok");
        return body;
    }

    private ResponseEntity<?> enviar(Map<String, String> body) {
        return controller.enviarMensaje(body, new MockHttpServletRequest());
    }

    @Test
    @DisplayName("«José & Ana» llega tal cual en el asunto, sin escapes de HTML")
    void asunto_conTildeYAmpersand_legible() {
        ResponseEntity<?> resp = enviar(cuerpoValido());

        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        ArgumentCaptor<String> asunto = ArgumentCaptor.forClass(String.class);
        verify(emailService).send(anyString(), asunto.capture(), anyString());
        assertThat(asunto.getValue())
            .isEqualTo("Nuevo mensaje de contacto — José & Ana")
            .doesNotContain("&amp;", "&eacute;");
    }

    @Test
    @DisplayName("El cuerpo HTML mantiene el escape de etiquetas y el asunto no")
    void cuerpo_conEtiquetas_sigueEscapado() {
        Map<String, String> body = cuerpoValido();
        body.put("nombre", "<b>José</b> & Ana");
        body.put("mensaje", "Ver <script>alert(1)</script> esto");

        enviar(body);

        ArgumentCaptor<String> asunto = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(emailService).send(anyString(), asunto.capture(), html.capture());
        assertThat(asunto.getValue()).contains("<b>José</b> & Ana");
        assertThat(html.getValue())
            .contains("&lt;b&gt;Jos")
            .contains("&amp; Ana")
            .contains("&lt;script&gt;alert(1)&lt;/script&gt;")
            .doesNotContain("<script>");
    }

    @Test
    @DisplayName("Saltos de línea y tabuladores en el nombre se convierten en un solo espacio")
    void asunto_conCaracteresDeControl_unSoloEspacio() {
        Map<String, String> body = cuerpoValido();
        body.put("nombre", "José\r\n\t &   Ana \u0000 ");

        enviar(body);

        ArgumentCaptor<String> asunto = ArgumentCaptor.forClass(String.class);
        verify(emailService).send(anyString(), asunto.capture(), anyString());
        assertThat(asunto.getValue())
            .isEqualTo("Nuevo mensaje de contacto — José & Ana")
            .doesNotContain("\r", "\n", "\t", "  ");
    }

    @Test
    @DisplayName("Campos enviados como null responden 400 de campos incompletos, no error 500")
    void camposNulos_respuesta400() {
        Map<String, String> body = cuerpoValido();
        body.put("nombre", null);

        ResponseEntity<?> resp = enviar(body);

        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(((Map<?, ?>) resp.getBody()).get("error")).isEqualTo("Campos requeridos incompletos");
        verify(emailService, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("Campos ausentes responden 400 de campos incompletos")
    void camposAusentes_respuesta400() {
        Map<String, String> body = new HashMap<>();
        body.put("correo", "jose@example.com");
        body.put("turnstileToken", "tok");

        ResponseEntity<?> resp = enviar(body);

        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(((Map<?, ?>) resp.getBody()).get("error")).isEqualTo("Campos requeridos incompletos");
        verify(emailService, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("Anti-bot rechaza la petición antes de leer los demás campos")
    void antiBot_rechazado() {
        when(guard.verificado(anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(false);
        Map<String, String> body = cuerpoValido();
        body.remove("nombre");

        ResponseEntity<?> resp = enviar(body);

        assertThat(resp.getStatusCode().value()).isEqualTo(400);
        assertThat(((Map<?, ?>) resp.getBody()).get("error"))
            .isEqualTo(TurnstileFormGuard.MSG_ANTI_BOT);
        verify(emailService, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("Si el envío falla, el registro solo muestra la clase del error, sin datos de la persona")
    void falloDeEnvio_logSinDatosPersonales() {
        doThrow(new IllegalStateException("José & Ana jose@example.com mensaje privado"))
            .when(emailService).send(anyString(), anyString(), anyString());

        ResponseEntity<?> resp = enviar(cuerpoValido());

        assertThat(resp.getStatusCode().value()).isEqualTo(500);
        assertThat(((Map<?, ?>) resp.getBody()).get("error")).isEqualTo("No se pudo enviar el mensaje");
        List<ILoggingEvent> eventos = logs.list;
        assertThat(eventos).isNotEmpty();
        for (ILoggingEvent evento : eventos) {
            assertThat(evento.getLevel()).isEqualTo(Level.WARN);
            assertThat(evento.getFormattedMessage())
                .contains("IllegalStateException")
                .doesNotContain("José", "Ana", "jose@example.com", "mensaje privado", "RuntimeException");
        }
    }
}
