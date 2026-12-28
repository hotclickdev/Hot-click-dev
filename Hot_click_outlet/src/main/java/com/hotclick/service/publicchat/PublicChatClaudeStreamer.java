package com.hotclick.service.publicchat;

import com.hotclick.service.ai.UsoTokens;
import com.hotclick.service.ai.ClaudeUsoRegistrador;
import com.hotclick.service.ai.FiltroSalidaIa;
import com.hotclick.service.ai.FiltroSalidaStream;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

@Component
class PublicChatClaudeStreamer {

    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10)).build();

    @Value("${anthropic.api-key:}")
    private String apiKey;

    @Value("${anthropic.model:claude-haiku-4-5-20251001}")
    private String model;

    private final ObjectMapper objectMapper;
    private final PublicChatPromptBuilder promptBuilder;
    private final PublicChatMockResponses mockResponses;
    private final ClaudeUsoRegistrador usoRegistrador;
    private final FiltroSalidaIa filtroSalida;

    PublicChatClaudeStreamer(ObjectMapper objectMapper,
                             PublicChatPromptBuilder promptBuilder,
                             PublicChatMockResponses mockResponses,
                             ClaudeUsoRegistrador usoRegistrador,
                             FiltroSalidaIa filtroSalida) {
        this.objectMapper = objectMapper;
        this.promptBuilder = promptBuilder;
        this.mockResponses = mockResponses;
        this.usoRegistrador = usoRegistrador;
        this.filtroSalida = filtroSalida;
    }

    public void streamClaudeResponse(Logger log, SseEmitter emitter, Long empresaId, String userMessage,
                                     List<Map<String, Object>> productos,
                                     List<Map<String, Object>> history,
                                     String nombreTienda, PublicChatPromptBuilder.Contacto contacto,
                                     boolean marketplace, String context,
                                     boolean isEnglish, boolean isGift,
                                     Long maxBudget, Set<String> negations,
                                     boolean afterHours, List<String> smartOpts, boolean mostrarFichas) {
        String systemPrompt = promptBuilder.buildSalesSystemPrompt(nombreTienda, marketplace, context, productos,
            new PublicChatPromptBuilder.Opciones(isEnglish, isGift, maxBudget, negations, afterHours, mostrarFichas),
            contacto);
        String fallback = mockResponses.generarRespuestaMock(productos, history, isEnglish);
        streamWithSystemPrompt(log, emitter, empresaId, userMessage, history, systemPrompt, fallback, smartOpts, isEnglish,
            contexto(contacto, userMessage));
    }

    public void streamAdvisor(Logger log, SseEmitter emitter, Long empresaId, String userMessage,
                              Map<String, Object> ficha, List<Map<String, Object>> history,
                              String nombreTienda, PublicChatPromptBuilder.Contacto contacto, boolean marketplace,
                              boolean isEnglish, boolean afterHours, List<String> smartOpts) {
        String systemPrompt = promptBuilder.buildAdvisorSystemPrompt(
            nombreTienda, marketplace, ficha, isEnglish, afterHours, contacto);
        String fallback = mockResponses.generarRespuestaAsesor(ficha, userMessage, isEnglish);
        streamWithSystemPrompt(log, emitter, empresaId, userMessage, history, systemPrompt, fallback, smartOpts, isEnglish,
            contexto(contacto, userMessage));
    }

    /** WhatsApp de atención, enlace de pago y mensaje del comprador para el filtro de salida. */
    static FiltroSalidaIa.Contexto contexto(PublicChatPromptBuilder.Contacto contacto, String userMessage) {
        PublicChatPromptBuilder.Contacto c = contacto == null ? PublicChatPromptBuilder.Contacto.NINGUNO : contacto;
        return new FiltroSalidaIa.Contexto(c.whatsapp(), c.enlacePago(), userMessage);
    }

    void streamWithSystemPrompt(Logger log, SseEmitter emitter, Long empresaId, String userMessage,
                                List<Map<String, Object>> history, String systemPrompt,
                                String fallback, List<String> smartOpts, boolean isEnglish,
                                FiltroSalidaIa.Contexto ctx) {
        // El fallback puede traer textos de la ficha: también pasa por el filtro de salida.
        String fallbackFiltrado = fallback == null ? null : filtroSalida.filtrarParaComprador(fallback, isEnglish, ctx);
        try {
            List<Map<String, Object>> messages = messagesParaClaude(history, userMessage);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("max_tokens", 400);
            body.put("stream", true);
            body.put("system", systemPrompt);
            body.put("messages", messages);

            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.anthropic.com/v1/messages"))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body), StandardCharsets.UTF_8))
                .build();

            HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofLines())
                .thenAccept(response -> procesarRespuesta(log, emitter, empresaId, response, smartOpts,
                    fallbackFiltrado, isEnglish, ctx))
                .exceptionally(ex -> {
                    log.error("[Chat] Claude call failed: {}", ex.getMessage());
                    enviarFallback(log, emitter, fallbackFiltrado, smartOpts);
                    return null;
                });
        } catch (Exception e) {
            log.error("[Chat] Build request error: {}", e.getMessage());
            try { emitter.complete(); } catch (Exception ae) { log.debug("SSE complete error: {}", ae.getMessage()); }
        }
    }

    /** Solo un 200 se procesa; cualquier otro estado deja rastro del fallo (sin el cuerpo) y envía el respaldo. */
    void procesarRespuesta(Logger log, SseEmitter emitter, Long empresaId, HttpResponse<Stream<String>> response,
                           List<String> smartOpts, String fallback, boolean isEnglish, FiltroSalidaIa.Contexto ctx) {
        Stream<String> lineas = response.body();
        if (response.statusCode() != 200) {
            log.warn("[Chat] Claude respondió estado {}", response.statusCode());
            if (lineas != null) lineas.close();
            enviarFallback(log, emitter, fallback, smartOpts);
            return;
        }
        enviarDeltas(log, emitter, empresaId, lineas, smartOpts, fallback,
            new FiltroSalidaStream(filtroSalida, isEnglish, ctx));
    }

    private List<Map<String, Object>> messagesParaClaude(List<Map<String, Object>> history, String userMessage) {
        List<Map<String, Object>> messages = new ArrayList<>();
        String lastRole = null;
        for (Map<String, Object> m : history) {
            String rol = String.valueOf(m.getOrDefault("rol", "")).trim();
            String texto = String.valueOf(m.getOrDefault("texto", "")).trim();
            if (texto.isBlank()) continue;
            String claudeRole = "assistant".equals(rol) || "bot".equals(rol) ? "assistant" : "user";
            if (claudeRole.equals(lastRole)) continue;
            messages.add(Map.of("role", claudeRole, "content", texto));
            lastRole = claudeRole;
        }
        if ("user".equals(lastRole) && !messages.isEmpty()) {
            messages.remove(messages.size() - 1);
        }
        messages.add(Map.of("role", "user", "content", userMessage));
        return messages;
    }

    /**
     * Reenvía el texto del modelo al cliente pasando por {@link FiltroSalidaStream}: nada sale
     * sin filtrar (teléfonos, SINPE, cuentas, correos, enlaces externos) y, si se habló de pago,
     * se cierra con la nota que remite al checkout.
     */
    void enviarDeltas(Logger log, SseEmitter emitter, Long empresaId,
                      Stream<String> lineas,
                      List<String> smartOpts, String fallback, boolean isEnglish) {
        enviarDeltas(log, emitter, empresaId, lineas, smartOpts, fallback,
            new FiltroSalidaStream(filtroSalida, isEnglish));
    }

    /** Igual, con el filtro ya armado (WhatsApp de atención y enlace de pago de esta conversación). */
    void enviarDeltas(Logger log, SseEmitter emitter, Long empresaId,
                      Stream<String> lineas,
                      List<String> smartOpts, String fallback, FiltroSalidaStream filtro) {
        if (lineas == null) {
            enviarFallback(log, emitter, fallback, smartOpts);
            return;
        }
        long[] uso = new long[4];
        boolean desconectado = false;
        try {
            Iterator<String> it = lineas.iterator();
            while (it.hasNext()) {
                String line = it.next();
                acumularUso(line, uso);
                if (!enviarTexto(log, emitter, filtro.agregar(textoDelta(log, line)))) {
                    desconectado = true;
                    break;
                }
            }
            registrarUsoStream(log, empresaId, uso);
            if (!desconectado) desconectado = !enviarTexto(log, emitter, filtro.cerrar());
            if (desconectado) {
                log.info("[Chat] Visitante desconectado; se corta la lectura del stream");
                try { emitter.complete(); } catch (Exception ae) { log.debug("SSE complete error: {}", ae.getMessage()); }
            } else {
                if (!filtro.huboTexto() && fallback != null && !fallback.isBlank()) {
                    emitter.send(SseEmitter.event().name("delta")
                        .data(objectMapper.writeValueAsString(Map.of("text", fallback))));
                }
                emitter.send(SseEmitter.event().name("done")
                    .data(objectMapper.writeValueAsString(Map.of("opts", smartOpts))));
                emitter.complete();
            }
        } catch (Exception e) {
            log.error("[Chat] Stream processing error: {}", e.getMessage());
            try { emitter.complete(); } catch (Exception ae) { log.debug("SSE complete error: {}", ae.getMessage()); }
        } finally {
            lineas.close();
        }
    }

    /**
     * Acumula el {@code usage} del stream de Claude: {@code message_start} trae input y caché
     * (y un output inicial) y {@code message_delta} trae el output acumulado final.
     * uso = [entrada, salida, cacheLectura, cacheEscritura].
     */
    void acumularUso(String line, long[] uso) {
        if (!line.startsWith("data: ") || !line.contains("usage")) return;
        try {
            JsonNode node = objectMapper.readTree(line.substring(6).trim());
            String type = node.path("type").asText();
            if ("message_start".equals(type)) {
                JsonNode u = node.path("message").path("usage");
                uso[0] = u.path("input_tokens").asLong(0);
                uso[1] = u.path("output_tokens").asLong(0);
                uso[2] = u.path("cache_read_input_tokens").asLong(0);
                uso[3] = u.path("cache_creation_input_tokens").asLong(0);
            } else if ("message_delta".equals(type)) {
                JsonNode u = node.path("usage");
                if (u.has("output_tokens")) uso[1] = u.path("output_tokens").asLong(0);
                if (u.has("input_tokens")) uso[0] = u.path("input_tokens").asLong(uso[0]);
                if (u.has("cache_read_input_tokens")) uso[2] = u.path("cache_read_input_tokens").asLong(uso[2]);
                if (u.has("cache_creation_input_tokens")) uso[3] = u.path("cache_creation_input_tokens").asLong(uso[3]);
            }
        } catch (Exception e) {
            // best-effort: un evento ilegible no debe cortar el stream
        }
    }

    private void registrarUsoStream(Logger log, Long empresaId, long[] uso) {
        try {
            usoRegistrador.registrar(empresaId, new UsoTokens(
                (int) Math.min(Integer.MAX_VALUE, uso[0]), (int) Math.min(Integer.MAX_VALUE, uso[1]), uso[2], uso[3]));
        } catch (RuntimeException e) {
            log.warn("[Chat] No se pudieron registrar tokens: {}", e.getClass().getSimpleName());
        }
    }

    /** Texto de un evento {@code content_block_delta}; "" si la línea no trae texto. */
    private String textoDelta(Logger log, String line) {
        if (!line.startsWith("data: ")) return "";
        try {
            JsonNode node = objectMapper.readTree(line.substring(6).trim());
            if (!"content_block_delta".equals(node.path("type").asText())) return "";
            return node.path("delta").path("text").asText("");
        } catch (Exception e) {
            log.debug("SSE delta error: {}", e.getMessage());
            return "";
        }
    }

    /** Devuelve false si el visitante ya no está conectado: hay que dejar de leer y cerrar el stream. */
    private boolean enviarTexto(Logger log, SseEmitter emitter, String text) {
        if (text == null || text.isEmpty()) return true;
        try {
            emitter.send(SseEmitter.event().name("delta")
                .data(objectMapper.writeValueAsString(Map.of("text", text))));
            return true;
        } catch (Exception e) {
            log.warn("[Chat] No se pudo enviar delta al visitante: {}", e.getClass().getSimpleName());
            return false;
        }
    }

    private void enviarFallback(Logger log, SseEmitter emitter, String fallback,
                                List<String> smartOpts) {
        try {
            emitter.send(SseEmitter.event().name("delta")
                .data(objectMapper.writeValueAsString(Map.of("text", fallback))));
            emitter.send(SseEmitter.event().name("done")
                .data(objectMapper.writeValueAsString(Map.of("opts", smartOpts))));
            emitter.complete();
        } catch (Exception e) { log.debug("SSE fallback error: {}", e.getMessage()); }
    }
}
