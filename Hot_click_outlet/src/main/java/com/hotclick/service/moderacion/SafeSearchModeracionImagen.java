package com.hotclick.service.moderacion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Segunda señal independiente: Google Cloud Vision SafeSearch (adult, violence, racy).
 * Es determinista e inmune a texto inyectado en la imagen, que es el punto débil del LLM.
 * La llave va en el encabezado {@code x-goog-api-key}, nunca en la URL (no queda en logs de proxies).
 */
@Component
public class SafeSearchModeracionImagen implements ProveedorModeracionImagen {

    private static final Logger log = LoggerFactory.getLogger(SafeSearchModeracionImagen.class);
    private static final String URL = "https://vision.googleapis.com/v1/images:annotate";

    private final RestTemplate rest;
    private final ObjectMapper mapper = new ObjectMapper();

    @Value("${google.vision.api-key:}")
    String apiKey;

    public SafeSearchModeracionImagen() {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(3_000);
        f.setReadTimeout(10_000);
        this.rest = new RestTemplate(f);
    }

    SafeSearchModeracionImagen(RestTemplate rest) {
        this.rest = rest;
    }

    @Override
    public String nombre() {
        return "safesearch";
    }

    @Override
    public boolean configurado() {
        return apiKey != null && !apiKey.isBlank();
    }

    @Override
    public ResultadoProveedor analizar(byte[] jpegReducido) {
        if (!configurado()) return ResultadoProveedor.sinConfigurar(nombre());
        try {
            Map<String, Object> request = Map.of(
                "image", Map.of("content", Base64.getEncoder().encodeToString(jpegReducido)),
                "features", List.of(Map.of("type", "SAFE_SEARCH_DETECTION")));
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("x-goog-api-key", apiKey);
            String body = mapper.writeValueAsString(Map.of("requests", List.of(request)));
            String respuesta = rest.postForObject(URL, new HttpEntity<>(body, headers), String.class);
            return interpretar(mapper.readTree(respuesta == null ? "{}" : respuesta));
        } catch (Exception e) {
            log.warn("[moderacion-imagen] SafeSearch no respondió: {}", e.getClass().getSimpleName());
            return ResultadoProveedor.error(nombre(), "servicio no disponible");
        }
    }

    ResultadoProveedor interpretar(JsonNode root) {
        JsonNode r = root.path("responses").path(0);
        if (r.has("error")) return ResultadoProveedor.error(nombre(), "error del servicio");
        JsonNode ss = r.path("safeSearchAnnotation");
        if (!ss.isObject()) return ResultadoProveedor.error(nombre(), "respuesta sin clasificación");
        Map<String, Double> puntajes = new LinkedHashMap<>();
        puntajes.put(PoliticaModeracionImagen.ADULT, PoliticaModeracionImagen.desdeProbabilidad(ss.path("adult").asText(null)));
        puntajes.put(PoliticaModeracionImagen.VIOLENCE, PoliticaModeracionImagen.desdeProbabilidad(ss.path("violence").asText(null)));
        puntajes.put(PoliticaModeracionImagen.RACY, PoliticaModeracionImagen.desdeProbabilidad(ss.path("racy").asText(null)));
        return new ResultadoProveedor(nombre(), true, true, puntajes, null);
    }
}
