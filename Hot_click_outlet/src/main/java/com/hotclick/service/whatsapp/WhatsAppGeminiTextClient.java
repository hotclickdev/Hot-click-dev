package com.hotclick.service.whatsapp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

/**
 * Personaliza el texto de WhatsApp con Gemini. Hallazgo 8: apagado por defecto
 * ({@code hotclick.whatsapp.gemini.habilitado=false}); así se usa siempre la plantilla fija
 * ({@link WhatsAppHelpers#fallback}) y ningún dato de terceros (nombres, productos) pasa por un modelo
 * que escribe mensajes que salen solos desde el número oficial. Si se enciende, la llave va en el
 * encabezado {@code x-goog-api-key}, nunca en la URL.
 */
@Component
class WhatsAppGeminiTextClient {

    static final String URL_GEMINI = "https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent";

    private static final Logger log = LoggerFactory.getLogger(WhatsAppGeminiTextClient.class);

    @Value("${google.gemini.api-key:}")
    String geminiKey;

    @Value("${hotclick.whatsapp.gemini.habilitado:false}")
    boolean habilitado;

    private final RestTemplate rest;

    @Autowired
    WhatsAppGeminiTextClient() {
        this(httpClient());
    }

    WhatsAppGeminiTextClient(RestTemplate rest) {
        this.rest = rest;
    }

    String generarTexto(WaPlantilla plantilla, Map<String, String> ctx) {
        if (!habilitado) return WhatsAppHelpers.fallback(plantilla, ctx);
        String prompt = plantilla.promptTemplate;
        for (Map.Entry<String, String> e : ctx.entrySet()) {
            prompt = prompt.replace("{{" + e.getKey() + "}}", e.getValue() != null ? e.getValue() : "");
        }
        try {
            String resultado = llamarGeminiTexto(prompt);
            if (resultado != null && !resultado.isBlank()) return WhatsAppHelpers.limpiarTexto(resultado);
        } catch (Exception e) {
            log.warn("Gemini no disponible para WA, usando fallback: {}", e.getMessage());
        }
        return WhatsAppHelpers.fallback(plantilla, ctx);
    }

    private String llamarGeminiTexto(String prompt) {
        try {
            var parts = List.of(Map.of("text", prompt));
            Map<String, Object> body = Map.of(
                "contents", List.of(Map.of("parts", parts)),
                "generationConfig", Map.of("temperature", 0.85, "maxOutputTokens", 120)
            );
            String apiKey = obtenerGeminiKey();
            if (apiKey == null || apiKey.isBlank()) return null;

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("x-goog-api-key", apiKey);

            ResponseEntity<Map> resp = rest.exchange(
                URL_GEMINI, HttpMethod.POST, new HttpEntity<>(body, headers), Map.class);

            Map<?, ?> respBody = resp.getBody();
            if (respBody == null) return null;
            @SuppressWarnings("unchecked")
            List<?> candidates = (List<?>) respBody.get("candidates");
            if (candidates == null || candidates.isEmpty()) return null;
            @SuppressWarnings("unchecked")
            Map<?, ?> content = (Map<?, ?>) ((Map<?, ?>) candidates.get(0)).get("content");
            @SuppressWarnings("unchecked")
            List<?> resParts = (List<?>) content.get("parts");
            return (String) ((Map<?, ?>) resParts.get(0)).get("text");
        } catch (Exception e) {
            log.debug("Gemini WA error: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    private static RestTemplate httpClient() {
        org.springframework.http.client.SimpleClientHttpRequestFactory f =
            new org.springframework.http.client.SimpleClientHttpRequestFactory();
        f.setConnectTimeout(5_000);
        f.setReadTimeout(10_000);
        return new RestTemplate(f);
    }

    private String obtenerGeminiKey() {
        return geminiKey;
    }
}
