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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Segunda señal independiente: Google Cloud Vision SafeSearch (adult, violence, racy).
 * Es determinista e inmune a texto inyectado en la imagen, que es el punto débil del LLM.
 * En la misma llamada pide TEXT_DETECTION (hallazgo 6): el texto leído se clasifica con {@link TextoEnImagen}
 * y solo se guardan las categorías (instrucciones, contacto, url), nunca el texto.
 * La llave va en el encabezado {@code x-goog-api-key}, nunca en la URL (no queda en logs de proxies).
 */
@Component
public class SafeSearchModeracionImagen implements ProveedorModeracionImagen {

    private static final Logger log = LoggerFactory.getLogger(SafeSearchModeracionImagen.class);
    private static final String URL = "https://vision.googleapis.com/v1/images:annotate";

    private final RestTemplate rest;
    private final ObjectMapper mapper = new ObjectMapper();

    /** Máximo de caracteres del texto leído que se clasifican (el resto se ignora). */
    static final int MAX_TEXTO = 5_000;

    @Value("${google.vision.api-key:}")
    String apiKey;

    /** TEXT_DETECTION en la misma llamada. Cuesta una unidad más de Vision por foto. */
    @Value("${hotclick.moderacion.imagenes.texto.habilitado:true}")
    boolean textoHabilitado = true;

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
        return analizar(jpegReducido, ContextoModeracion.GENERAL);
    }

    /**
     * En el espacio de contenido el OCR es obligatorio (aunque el ajuste general lo apague): sin leer el texto no se
     * puede asegurar que la foto venga sin textos encima. Además del resultado de siempre aporta {@code texto_superpuesto}.
     */
    @Override
    public ResultadoProveedor analizar(byte[] jpegReducido, ContextoModeracion contexto) {
        if (!configurado()) return ResultadoProveedor.sinConfigurar(nombre());
        boolean contenido = contexto != null && contexto.esContenido();
        try {
            Map<String, Object> request = Map.of(
                "image", Map.of("content", Base64.getEncoder().encodeToString(jpegReducido)),
                "features", features(contenido));
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("x-goog-api-key", apiKey);
            String body = mapper.writeValueAsString(Map.of("requests", List.of(request)));
            String respuesta = rest.postForObject(URL, new HttpEntity<>(body, headers), String.class);
            return interpretar(mapper.readTree(respuesta == null ? "{}" : respuesta), contenido);
        } catch (Exception e) {
            log.warn("[moderacion-imagen] SafeSearch no respondió: {}", e.getClass().getSimpleName());
            return ResultadoProveedor.error(nombre(), "servicio no disponible");
        }
    }

    private List<Map<String, String>> features(boolean contenido) {
        if (!textoHabilitado && !contenido) return List.of(Map.of("type", "SAFE_SEARCH_DETECTION"));
        return List.of(Map.of("type", "SAFE_SEARCH_DETECTION"), Map.of("type", "TEXT_DETECTION"));
    }

    ResultadoProveedor interpretar(JsonNode root) {
        return interpretar(root, false);
    }

    ResultadoProveedor interpretar(JsonNode root, boolean contenido) {
        JsonNode r = root.path("responses").path(0);
        if (r.has("error")) return ResultadoProveedor.error(nombre(), "error del servicio");
        JsonNode ss = r.path("safeSearchAnnotation");
        if (!ss.isObject()) return ResultadoProveedor.error(nombre(), "respuesta sin clasificación");
        Map<String, Double> puntajes = new LinkedHashMap<>();
        puntajes.put(PoliticaModeracionImagen.ADULT, PoliticaModeracionImagen.desdeProbabilidad(ss.path("adult").asText(null)));
        puntajes.put(PoliticaModeracionImagen.VIOLENCE, PoliticaModeracionImagen.desdeProbabilidad(ss.path("violence").asText(null)));
        puntajes.put(PoliticaModeracionImagen.RACY, PoliticaModeracionImagen.desdeProbabilidad(ss.path("racy").asText(null)));
        String detalle = null;
        if (contenido) {
            TextoEnImagen.Superpuesto nivel = TextoEnImagen.clasificarSuperpuesto(textoLeido(r));
            puntajes.put(PoliticaModeracionImagen.TEXTO_SUPERPUESTO, switch (nivel) {
                case RECHAZO -> 1.0;
                case DUDA -> 0.5;
                case NINGUNO -> 0.0;
            });
        }
        if (textoHabilitado || contenido) {
            Set<TextoEnImagen.Senal> senales = TextoEnImagen.clasificar(textoLeido(r));
            puntajes.put(PoliticaModeracionImagen.TEXTO_INSTRUCCIONES, senales.contains(TextoEnImagen.Senal.INSTRUCCIONES) ? 1.0 : 0.0);
            puntajes.put(PoliticaModeracionImagen.TEXTO_CONTACTO, senales.contains(TextoEnImagen.Senal.CONTACTO) ? 1.0 : 0.0);
            puntajes.put(PoliticaModeracionImagen.TEXTO_URL, senales.contains(TextoEnImagen.Senal.URL) ? 1.0 : 0.0);
            if (!senales.isEmpty()) {
                // Solo las categorías: el texto leído no va a logs ni a la base.
                detalle = "texto: " + senales.stream().map(x -> x.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining(","));
                log.info("[moderacion-imagen] texto en la imagen con señales {}", senales);
            }
        }
        return new ResultadoProveedor(nombre(), true, true, puntajes, detalle);
    }

    /** Texto completo leído por TEXT_DETECTION (primer elemento) o el de fullTextAnnotation. Recortado. */
    static String textoLeido(JsonNode respuesta) {
        String texto = respuesta.path("textAnnotations").path(0).path("description").asText("");
        if (texto.isBlank()) texto = respuesta.path("fullTextAnnotation").path("text").asText("");
        return texto.length() > MAX_TEXTO ? texto.substring(0, MAX_TEXTO) : texto;
    }
}
