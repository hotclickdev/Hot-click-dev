package com.hotclick.service.copilot;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** QA copiloto H6: aviso cuando la IA se corta por max_tokens, y tope de salida configurable. Cliente simulado. */
@DisplayName("Copiloto: stop_reason max_tokens agrega aviso (H6)")
class AiCopilotClaudeClientStopReasonTest {

    private AiCopilotClaudeClient cliente;
    private AiCopilotClaudeLoopHelper helper;
    private final ObjectMapper om = new ObjectMapper();

    @BeforeEach
    void setUp() {
        cliente = new AiCopilotClaudeClient();
        helper = mock(AiCopilotClaudeLoopHelper.class);
        ReflectionTestUtils.setField(cliente, "objectMapper", om);
        ReflectionTestUtils.setField(cliente, "loopHelper", helper);
        ReflectionTestUtils.setField(cliente, "claudeModel", "modelo-de-prueba");
    }

    private void respuesta(String stopReason, String texto) throws Exception {
        @SuppressWarnings("unchecked")
        HttpResponse<String> http = mock(HttpResponse.class);
        when(http.body()).thenReturn("{\"stop_reason\":\"" + stopReason + "\",\"content\":[{\"type\":\"text\",\"text\":\"x\"}],"
            + "\"usage\":{\"input_tokens\":10,\"output_tokens\":20}}");
        when(helper.enviarRonda(anyLong(), anyInt(), anyLong(), anyString())).thenReturn(http);
        when(helper.extraerTexto(org.mockito.ArgumentMatchers.any())).thenReturn(texto);
        when(helper.leerUso(org.mockito.ArgumentMatchers.any())).thenReturn(com.hotclick.service.ai.UsoTokens.de(10, 20));
    }

    @Test
    @DisplayName("max_tokens: la respuesta termina con el aviso corto")
    void maxTokensAgregaAviso() throws Exception {
        respuesta("max_tokens", "Tus ventas del mes fueron de");

        var r = cliente.ejecutarLoopClaude(1L, "sys", new ArrayList<>(), List.of(), true);

        assertThat(r.texto()).startsWith("Tus ventas del mes fueron de").endsWith(AiCopilotTextoRespuesta.AVISO_CORTADA);
    }

    @Test
    @DisplayName("end_turn: la respuesta no se toca")
    void endTurnSinAviso() throws Exception {
        respuesta("end_turn", "Listo.");

        assertThat(cliente.ejecutarLoopClaude(1L, "sys", new ArrayList<>(), List.of(), true).texto()).isEqualTo("Listo.");
    }

    @Test
    @DisplayName("max_tokens sin nada de texto: no se inventa una respuesta solo con el aviso")
    void maxTokensSinTexto() throws Exception {
        respuesta("max_tokens", "");

        assertThat(cliente.ejecutarLoopClaude(1L, "sys", new ArrayList<>(), List.of(), true).texto()).isBlank();
    }

    @Test
    @DisplayName("El recorte a 8.000 letras no se come el aviso")
    void recorteConservaAviso() {
        String largo = "a".repeat(9_000) + AiCopilotTextoRespuesta.AVISO_CORTADA;

        String r = AiCopilotTextoRespuesta.normalizar(largo, AiCopilotTextoRespuesta.MAX_CHARS);

        assertThat(r).hasSize(AiCopilotTextoRespuesta.MAX_CHARS).endsWith(AiCopilotTextoRespuesta.AVISO_CORTADA);
    }

    @Test
    @DisplayName("max_tokens del request: 2048 por defecto (antes 1024) y configurable; no cambia el modelo")
    void maxTokensDelRequest() throws Exception {
        String porDefecto = cliente.buildRequestBodyClaude("sys", List.of(Map.of("role", "user", "content", "hola")), List.of());
        assertThat(om.readTree(porDefecto).path("max_tokens").asInt()).isEqualTo(2048);
        assertThat(om.readTree(porDefecto).path("model").asText()).isEqualTo("modelo-de-prueba");

        ReflectionTestUtils.setField(cliente, "maxTokens", 4096);
        assertThat(om.readTree(cliente.buildRequestBodyClaude("sys", List.of(), List.of())).path("max_tokens").asInt()).isEqualTo(4096);
    }
}
