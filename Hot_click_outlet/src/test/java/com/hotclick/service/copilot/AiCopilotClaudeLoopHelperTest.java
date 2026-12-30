package com.hotclick.service.copilot;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** QA copiloto: dos timeouts seguidos devuelven null sin NPE; respuesta fallida no filtra el cuerpo. */
@DisplayName("Copiloto: dos tiempos agotados seguidos no rompen la consulta")
class AiCopilotClaudeLoopHelperTest {

    private AiCopilotClaudeLoopHelper helper;
    private AiCopilotClaudeRequestSender sender;

    @BeforeEach
    void setUp() {
        helper = new AiCopilotClaudeLoopHelper();
        sender = mock(AiCopilotClaudeRequestSender.class);
        ReflectionTestUtils.setField(helper, "objectMapper", new ObjectMapper());
        ReflectionTestUtils.setField(helper, "toolExecutor", mock(AiCopilotToolExecutor.class));
        ReflectionTestUtils.setField(helper, "requestSender", sender);
    }

    private HttpResponse<String> respuesta(int codigo) {
        @SuppressWarnings("unchecked")
        HttpResponse<String> http = mock(HttpResponse.class);
        when(http.statusCode()).thenReturn(codigo);
        when(http.body()).thenReturn("{\"type\":\"text\",\"text\":\"dato de la conversación\"}");
        return http;
    }

    private static final long PLAZO = System.currentTimeMillis() + 10_000;

    @Test
    @DisplayName("Dos timeouts seguidos: devuelve null sin excepción y reintenta solo una vez")
    void dosTimeoutsSeguidos() throws Exception {
        when(sender.enviar(anyString())).thenReturn(null);

        assertThat(helper.enviarRonda(1L, 2, PLAZO, "{}")).isNull();
        verify(sender, times(2)).enviar(anyString());
    }

    @Test
    @DisplayName("Timeout y luego respuesta 200: la ronda sigue")
    void timeoutYuegoOk() throws Exception {
        HttpResponse<String> ok = respuesta(200);
        when(sender.enviar(anyString())).thenReturn(null, ok);

        assertThat(helper.enviarRonda(1L, 1, PLAZO, "{}")).isEqualTo(ok);
        verify(sender, times(2)).enviar(anyString());
    }

    @Test
    @DisplayName("Respuesta 500: devuelve null y no lanza excepción")
    void respuestaQuinientos() throws Exception {
        HttpResponse<String> error = respuesta(500);
        when(sender.enviar(anyString())).thenReturn(error);

        assertThat(helper.enviarRonda(1L, 1, PLAZO, "{}")).isNull();
    }

    @Test
    @DisplayName("Plazo ya vencido: no se envía nada")
    void plazoVencido() throws Exception {
        long vencido = System.currentTimeMillis() - 1;

        assertThat(helper.enviarRonda(1L, 3, vencido, "{}")).isNull();
        verify(sender, never()).enviar(anyString());
    }
}
