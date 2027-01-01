package com.hotclick.service.copilot;

import com.hotclick.service.ai.UsoTokens;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.AccionPropuestaTelegram;
import com.hotclick.exception.IntegracionExternaException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AiCopilotClaudeClient {

    private static final int    MAX_TOOL_ROUNDS    = 4;
    private static final long   TOOL_LOOP_BUDGET_MS = 40_000;

    /**
     * Modelo del copiloto y del Asesor: Claude Haiku 5.5 por defecto, con su propia propiedad para no mover los
     * demás usos de {@code anthropic.model} (chat público, contador, catálogo…).
     */
    static final String MODELO_POR_DEFECTO = "claude-haiku-5-5";

    @Value("${hotclick.ia.copilot.modelo:" + MODELO_POR_DEFECTO + "}")
    private String claudeModel = MODELO_POR_DEFECTO;

    /** Tope de salida por ronda. Con modelos que razonan por defecto, el razonamiento cuenta dentro de este tope. */
    @Value("${hotclick.ia.copilot.max-tokens:2048}")
    private int maxTokens = 2048;

    @Autowired private ObjectMapper objectMapper;
    @Autowired private AiCopilotClaudeLoopHelper loopHelper;

    /** Modelo que usan el copiloto y el Asesor (también el clasificador de tema). */
    public String modelo() {
        return claudeModel;
    }

    public record ResultadoLoopClaude(String texto, int tokensIn, int tokensOut,
                                      long tokensCacheLectura, long tokensCacheEscritura,
                                      AccionPropuestaTelegram accionPropuesta) {
        /** Sin tokens de caché. */
        public ResultadoLoopClaude(String texto, int tokensIn, int tokensOut, AccionPropuestaTelegram accionPropuesta) {
            this(texto, tokensIn, tokensOut, 0L, 0L, accionPropuesta);
        }

        public UsoTokens uso() {
            return new UsoTokens(tokensIn, tokensOut, tokensCacheLectura, tokensCacheEscritura);
        }
    }

    /**
     * Loop compartido de tool-calling de Claude — usado por chatSync y chatSyncConAcciones.
     * Retorna {@code null} cuando el proveedor falló (timeout agotado, HTTP no-2xx): el
     * caller decide su propio fallback, igual que antes de este refactor.
     */
    public ResultadoLoopClaude ejecutarLoopClaude(Long empresaId, String systemPrompt,
            List<Map<String, Object>> messages, List<Map<String, Object>> tools, boolean esDueno)
            throws IOException, InterruptedException {
        UsoTokens usoTotal = UsoTokens.VACIO;
        String texto = null;
        AccionPropuestaTelegram[] accionHolder = new AccionPropuestaTelegram[1];
        long deadline = System.currentTimeMillis() + TOOL_LOOP_BUDGET_MS;

        for (int ronda = 0; ronda < MAX_TOOL_ROUNDS; ronda++) {
            String requestBody = buildRequestBodyClaude(systemPrompt, messages, tools);
            HttpResponse<String> response = loopHelper.enviarRonda(empresaId, ronda, deadline, requestBody);
            if (response == null) return null;

            JsonNode node    = objectMapper.readTree(response.body());
            JsonNode content = node.path("content");
            usoTotal = usoTotal.mas(loopHelper.leerUso(node));

            if ("tool_use".equals(node.path("stop_reason").asText(""))) {
                loopHelper.procesarToolUse(empresaId, content, messages, accionHolder, esDueno);
                continue;
            }

            texto = loopHelper.extraerTexto(content);
            if (!texto.isBlank() && "max_tokens".equals(node.path("stop_reason").asText(""))) {
                // La IA llegó al límite de salida: el texto termina a media frase. Se avisa en vez de callar.
                texto = texto + AiCopilotTextoRespuesta.AVISO_CORTADA;
            }
            break;
        }

        return new ResultadoLoopClaude(texto, usoTotal.entrada(), usoTotal.salida(),
            usoTotal.cacheLectura(), usoTotal.cacheEscritura(), accionHolder[0]);
    }

    /**
     * Request para la Messages API de Claude — a diferencia de OpenAI/NVIDIA, el
     * system prompt va en un campo top-level, no como mensaje con role "system".
     */
    String buildRequestBodyClaude(String systemPrompt, List<Map<String, Object>> messages,
                                          List<Map<String, Object>> tools) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model",      claudeModel);
            body.put("max_tokens", maxTokens);
            body.put("system",     systemPrompt);
            body.put("messages",   messages);
            if (!tools.isEmpty()) {
                body.put("tools", tools);
            }
            return objectMapper.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            throw new IntegracionExternaException("claude-api", IntegracionExternaException.Tipo.RESPUESTA_INVALIDA,
                "No se pudo serializar el request a Claude API", e);
        }
    }
}
