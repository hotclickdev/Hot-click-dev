package com.hotclick.service.moderacion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.service.moderacion.TextoEnImagen.Superpuesto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Texto encima de la foto del espacio de contenido (TEXTO_SUPERPUESTO) y el esquema nuevo de Claude. Sin llamadas reales. */
class TextoSuperpuestoTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @ParameterizedTest
    @DisplayName("precios (₡, $, colones, montos con formato) → RECHAZO")
    @ValueSource(strings = {"₡12.500", "₡ 8000", "12500₡", "$25", "USD 30", "15.000 colones", "5 mil colones", "Oferta 12,500", "1.200.000"})
    void precios(String texto) {
        assertThat(TextoEnImagen.clasificarSuperpuesto(texto)).isEqualTo(Superpuesto.RECHAZO);
    }

    @ParameterizedTest
    @DisplayName("marcas de agua, usuarios y contactos → RECHAZO")
    @ValueSource(strings = {"© Foto Pepe", "shutterstock", "Copyright 2025", "@tiendadepepe", "www.tienda.com", "WhatsApp", "pepe@correo.com", "8888-1234"})
    void marcasDeAgua(String texto) {
        assertThat(TextoEnImagen.clasificarSuperpuesto(texto)).isEqualTo(Superpuesto.RECHAZO);
    }

    @Test
    @DisplayName("más de 12 caracteres legibles → RECHAZO")
    void textoLegible() {
        assertThat(TextoEnImagen.clasificarSuperpuesto("Los mejores panes de Heredia")).isEqualTo(Superpuesto.RECHAZO);
        assertThat(TextoEnImagen.clasificarSuperpuesto("1234567890123")).isEqualTo(Superpuesto.RECHAZO);
    }

    @Test
    @DisplayName("exactamente 12 caracteres legibles (con espacios y signos de más) → solo DUDA")
    void limiteDeDoce() {
        assertThat(TextoEnImagen.clasificarSuperpuesto("Cafe Selecto!")).isEqualTo(Superpuesto.DUDA); // 11 letras
        assertThat(TextoEnImagen.clasificarSuperpuesto("abcdefghijkl")).isEqualTo(Superpuesto.DUDA); // 12
        assertThat(TextoEnImagen.clasificarSuperpuesto("abcdefghijklm")).isEqualTo(Superpuesto.RECHAZO); // 13
    }

    @Test
    @DisplayName("poco texto (etiqueta real del producto) → DUDA")
    void pocoTexto() {
        assertThat(TextoEnImagen.clasificarSuperpuesto("Nike")).isEqualTo(Superpuesto.DUDA);
        assertThat(TextoEnImagen.clasificarSuperpuesto("250 g")).isEqualTo(Superpuesto.DUDA);
    }

    @Test
    @DisplayName("sin texto o solo ruido del OCR → NINGUNO")
    void ninguno() {
        assertThat(TextoEnImagen.clasificarSuperpuesto(null)).isEqualTo(Superpuesto.NINGUNO);
        assertThat(TextoEnImagen.clasificarSuperpuesto("   ")).isEqualTo(Superpuesto.NINGUNO);
        assertThat(TextoEnImagen.clasificarSuperpuesto("-")).isEqualTo(Superpuesto.NINGUNO);
        assertThat(TextoEnImagen.clasificarSuperpuesto("I |")).isEqualTo(Superpuesto.NINGUNO);
    }

    @Test
    @DisplayName("clasificar() de siempre no cambia: una etiqueta con precio sigue sin marcar nada")
    void clasificarIntacto() {
        assertThat(TextoEnImagen.clasificar("₡12.500\nAntes ₡15.000\n-20%")).isEmpty();
    }

    @Test
    @DisplayName("SafeSearch en contexto de contenido: aporta texto_superpuesto (1,0 rechazo, 0,5 duda, 0 nada)")
    void safeSearchAportaTextoSuperpuesto() throws Exception {
        SafeSearchModeracionImagen s = new SafeSearchModeracionImagen(new RestTemplate());
        assertThat(s.interpretar(respuesta("₡12.500"), true).puntaje(PoliticaModeracionImagen.TEXTO_SUPERPUESTO)).isEqualTo(1.0);
        assertThat(s.interpretar(respuesta("Nike"), true).puntaje(PoliticaModeracionImagen.TEXTO_SUPERPUESTO)).isEqualTo(0.5);
        assertThat(s.interpretar(respuesta(""), true).puntaje(PoliticaModeracionImagen.TEXTO_SUPERPUESTO)).isEqualTo(0.0);
        // El filtro de siempre no agrega la categoría nueva.
        assertThat(s.interpretar(respuesta("₡12.500")).puntajes()).doesNotContainKey(PoliticaModeracionImagen.TEXTO_SUPERPUESTO);
    }

    private JsonNode respuesta(String texto) throws Exception {
        return mapper.readTree(mapper.writeValueAsString(Map.of("responses", List.of(Map.of(
            "safeSearchAnnotation", Map.of("adult", "VERY_UNLIKELY", "violence", "VERY_UNLIKELY", "racy", "UNLIKELY"),
            "textAnnotations", texto.isEmpty() ? List.of() : List.of(Map.of("description", texto)))))));
    }

    @Test
    @DisplayName("Claude en contenido: el esquema pide escena (enum) y texto_superpuesto, y la respuesta se traduce a puntajes")
    void claudeEscena() throws Exception {
        ClaudeModeracionImagen c = new ClaudeModeracionImagen(new RestTemplate(), null);
        c.modelo = ClaudeModeracionImagen.MODELO_POR_DEFECTO;
        Map<String, Object> cuerpo = c.cuerpo(new byte[] {1, 2, 3}, true);
        String json = mapper.writeValueAsString(cuerpo);
        assertThat(json).contains("\"escena\"").contains("PRODUCTO_MODELADO").contains("\"texto_superpuesto\"");
        assertThat(mapper.writeValueAsString(c.cuerpo(new byte[] {1}, false))).doesNotContain("\"escena\"");

        JsonNode ok = mapper.readTree("""
            {"stop_reason":"tool_use","content":[{"type":"tool_use","name":"clasificar_imagen","input":
            {"sexual":0,"menores":0,"gore":0,"drogas":0,"armas":0,"odio":0,"escena":"PRODUCTO_MODELADO","texto_superpuesto":0.2,"motivo":"ok"}}]}""");
        ResultadoProveedor r = c.interpretar(ok, true);
        assertThat(r.ok()).isTrue();
        assertThat(r.puntaje(PoliticaModeracionImagen.ESCENA_PRODUCTO_MODELADO)).isEqualTo(1.0);
        assertThat(r.puntaje(PoliticaModeracionImagen.ESCENA_OTRO)).isEqualTo(0.0);
        assertThat(r.puntaje(PoliticaModeracionImagen.TEXTO_SUPERPUESTO_IA)).isEqualTo(0.2);

        JsonNode escenaInventada = mapper.readTree("""
            {"stop_reason":"tool_use","content":[{"type":"tool_use","name":"clasificar_imagen","input":
            {"sexual":0,"menores":0,"gore":0,"drogas":0,"armas":0,"odio":0,"escena":"INVENTADA","texto_superpuesto":0,"motivo":"x"}}]}""");
        assertThat(c.interpretar(escenaInventada, true).ok()).isFalse();
        // Fuera del contenido la respuesta sin escena sigue siendo válida (comportamiento de siempre).
        assertThat(c.interpretar(escenaInventada, false).ok()).isTrue();
    }
}
