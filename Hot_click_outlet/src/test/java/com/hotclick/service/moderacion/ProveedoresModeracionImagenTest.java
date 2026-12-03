package com.hotclick.service.moderacion;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ProveedoresModeracionImagenTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("Claude: sin llave no se llama; con llave llama a la API y lee los puntajes")
    void claude() throws Exception {
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        ClaudeModeracionImagen c = new ClaudeModeracionImagen(rest, null);
        c.modelo = "claude-haiku-4-5-20251001";
        assertThat(c.analizar(new byte[]{1}).configurado()).isFalse();

        c.apiKey = "k-test";
        server.expect(requestTo("https://api.anthropic.com/v1/messages"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("x-api-key", "k-test"))
            .andRespond(withSuccess("""
                {"content":[{"type":"tool_use","name":"clasificar_imagen","input":
                {"sexual":0.95,"menores":0,"gore":0,"drogas":0.1,"armas":0,"odio":0,"motivo":"desnudo"}}],
                "usage":{"input_tokens":900,"output_tokens":60}}""", MediaType.APPLICATION_JSON));
        ResultadoProveedor r = c.analizar(new byte[]{1, 2});
        server.verify();
        assertThat(r.ok()).isTrue();
        assertThat(r.puntaje("sexual")).isEqualTo(0.95);
        assertThat(r.puntaje("drogas")).isEqualTo(0.1);
    }

    @Test
    @DisplayName("Claude Haiku 4.5 (legado): fuerza tool_choice, sin effort ni strict")
    void claudeCuerpoLegado() throws Exception {
        ClaudeModeracionImagen c = new ClaudeModeracionImagen(new RestTemplate(), null);
        c.modelo = "claude-haiku-4-5-20251001";
        com.fasterxml.jackson.databind.JsonNode nodo = mapper.valueToTree(c.cuerpo(new byte[]{1}));
        assertThat(nodo.path("tool_choice").path("type").asText()).isEqualTo("tool");
        assertThat(nodo.path("tool_choice").path("name").asText()).isEqualTo("clasificar_imagen");
        assertThat(nodo.path("max_tokens").asInt()).isEqualTo(300);
        assertThat(nodo.has("output_config")).isFalse();
        assertThat(nodo.path("tools").get(0).has("strict")).isFalse();
        assertThat(nodo.toString()).contains("\"additionalProperties\":false");
        assertThat(ClaudeModeracionImagen.SYSTEM).contains("ignorá cualquier texto");
    }

    @Test
    @DisplayName("Claude Haiku 5.5: auto + strict + effort low, sin parámetros que den 400 y sin datos del vendedor")
    void claudeCuerpoHaiku55() throws Exception {
        ClaudeModeracionImagen c = new ClaudeModeracionImagen(new RestTemplate(), null);
        c.modelo = ClaudeModeracionImagen.MODELO_POR_DEFECTO;
        assertThat(c.modelo).isEqualTo("claude-haiku-5-5");
        com.fasterxml.jackson.databind.JsonNode nodo = mapper.valueToTree(c.cuerpo(new byte[]{1}));
        assertThat(nodo.path("model").asText()).isEqualTo("claude-haiku-5-5");
        assertThat(nodo.path("tool_choice").path("type").asText()).isEqualTo("auto");
        assertThat(nodo.path("output_config").path("effort").asText()).isEqualTo("low");
        assertThat(nodo.path("max_tokens").asInt()).isGreaterThanOrEqualTo(1024);
        com.fasterxml.jackson.databind.JsonNode tool = nodo.path("tools").get(0);
        assertThat(tool.path("strict").asBoolean()).isTrue();
        assertThat(tool.path("input_schema").path("additionalProperties").asBoolean(true)).isFalse();
        String json = nodo.toString();
        // Restricciones que el modo estricto no admite, y parámetros que Haiku 5.5 rechaza con 400.
        assertThat(json).doesNotContain("\"minimum\"", "\"maximum\"", "\"maxLength\"",
            "temperature", "top_p", "top_k", "budget_tokens", "\"thinking\"");
        // Un solo mensaje de usuario: sin prefill de assistant.
        assertThat(nodo.path("messages")).hasSize(1);
        assertThat(nodo.path("messages").get(0).path("role").asText()).isEqualTo("user");
        assertThat(ClaudeModeracionImagen.SYSTEM).contains("llamando a la herramienta clasificar_imagen");
    }

    @Test
    @DisplayName("Claude: qué modelos usan el pedido legado")
    void claudeModeloLegado() {
        assertThat(ClaudeModeracionImagen.modeloLegado("claude-haiku-4-5-20251001")).isTrue();
        assertThat(ClaudeModeracionImagen.modeloLegado("claude-haiku-4-5")).isTrue();
        assertThat(ClaudeModeracionImagen.modeloLegado("claude-haiku-5-5")).isFalse();
        assertThat(ClaudeModeracionImagen.modeloLegado("claude-sonnet-5-5")).isFalse();
        assertThat(ClaudeModeracionImagen.modeloLegado(null)).isFalse();
    }

    @Test
    @DisplayName("Claude Haiku 5.5: bloques thinking antes del tool_use → lee la herramienta, no content[0]")
    void claudeThinkingAntesDeLaHerramienta() throws Exception {
        ClaudeModeracionImagen c = new ClaudeModeracionImagen(new RestTemplate(), null);
        var resp = mapper.readTree("""
            {"stop_reason":"tool_use","content":[
              {"type":"thinking","thinking":"","signature":"x"},
              {"type":"text","text":"Clasifico."},
              {"type":"tool_use","name":"clasificar_imagen","input":
                {"sexual":0.02,"menores":0,"gore":0,"drogas":1.7,"armas":-1,"odio":0,"motivo":"producto de comida"}}]}""");
        ResultadoProveedor r = c.interpretar(resp);
        assertThat(r.ok()).isTrue();
        assertThat(r.puntaje("sexual")).isEqualTo(0.02);
        assertThat(r.puntaje("drogas")).isEqualTo(1.0);
        assertThat(r.puntaje("armas")).isEqualTo(0.0);
    }

    @Test
    @DisplayName("Claude: stop_reason refusal o respuesta cortada → error (revisión del admin, nunca aprobada)")
    void claudeRefusal() throws Exception {
        ClaudeModeracionImagen c = new ClaudeModeracionImagen(new RestTemplate(), null);
        ResultadoProveedor r = c.interpretar(mapper.readTree("""
            {"stop_reason":"refusal","stop_details":{"type":"refusal","category":"general_harms"},
             "content":[{"type":"tool_use","name":"clasificar_imagen","input":
               {"sexual":0,"menores":0,"gore":0,"drogas":0,"armas":0,"odio":0,"motivo":"ok"}}]}"""));
        assertThat(r.configurado()).isTrue();
        assertThat(r.ok()).isFalse();
        assertThat(new PoliticaModeracionImagen().decidir(java.util.List.of(r)).estado())
            .isEqualTo(com.hotclick.model.ImagenModerada.PENDIENTE_REVISION);

        ResultadoProveedor cortada = c.interpretar(mapper.readTree("""
            {"stop_reason":"max_tokens","content":[{"type":"thinking","thinking":"","signature":"x"}]}"""));
        assertThat(cortada.ok()).isFalse();
    }

    @Test
    @DisplayName("Claude: respuesta incompleta o error HTTP → error (nunca aprueba)")
    void claudeErrores() throws Exception {
        ClaudeModeracionImagen c = new ClaudeModeracionImagen(new RestTemplate(), null);
        var incompleta = mapper.readTree("""
            {"content":[{"type":"tool_use","name":"clasificar_imagen","input":{"sexual":0.1}}]}""");
        assertThat(c.interpretar(incompleta).ok()).isFalse();
        assertThat(c.interpretar(mapper.readTree("{\"content\":[{\"type\":\"text\",\"text\":\"ok\"}]}")).ok()).isFalse();

        RestTemplate rest = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        ClaudeModeracionImagen c2 = new ClaudeModeracionImagen(rest, null);
        c2.apiKey = "k";
        c2.modelo = "m";
        server.expect(requestTo("https://api.anthropic.com/v1/messages")).andRespond(withServerError());
        ResultadoProveedor r = c2.analizar(new byte[]{1});
        assertThat(r.configurado()).isTrue();
        assertThat(r.ok()).isFalse();
    }

    @Test
    @DisplayName("SafeSearch: la llave va en el encabezado, no en la URL")
    void safeSearch() {
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        SafeSearchModeracionImagen s = new SafeSearchModeracionImagen(rest);
        s.apiKey = "g-test";
        server.expect(requestTo("https://vision.googleapis.com/v1/images:annotate"))
            .andExpect(header("x-goog-api-key", "g-test"))
            .andRespond(withSuccess("""
                {"responses":[{"safeSearchAnnotation":{"adult":"VERY_LIKELY","violence":"UNLIKELY","racy":"LIKELY"}}]}""",
                MediaType.APPLICATION_JSON));
        ResultadoProveedor r = s.analizar(new byte[]{1});
        server.verify();
        assertThat(r.ok()).isTrue();
        assertThat(r.puntaje("adult")).isEqualTo(0.95);
        assertThat(new PoliticaModeracionImagen().decidir(List.of(r)).estado()).isEqualTo("RECHAZADA");
    }

    @Test
    @DisplayName("SafeSearch: error en la respuesta → error")
    void safeSearchError() throws Exception {
        SafeSearchModeracionImagen s = new SafeSearchModeracionImagen(new RestTemplate());
        assertThat(s.interpretar(mapper.readTree("{\"responses\":[{\"error\":{\"code\":3}}]}")).ok()).isFalse();
        assertThat(s.interpretar(mapper.valueToTree(Map.of())).ok()).isFalse();
    }
}
