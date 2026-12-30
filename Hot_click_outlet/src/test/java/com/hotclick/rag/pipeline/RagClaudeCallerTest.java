package com.hotclick.rag.pipeline;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.exception.IntegracionExternaException;
import com.hotclick.rag.dto.ProductoContexto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

@DisplayName("RagClaudeCaller — lectura completa de la respuesta de Claude")
class RagClaudeCallerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @SuppressWarnings("unchecked")
    private HttpResponse<String> respuesta(int codigo, String cuerpo) {
        HttpResponse<String> r = mock(HttpResponse.class);
        doReturn(codigo).when(r).statusCode();
        doReturn(cuerpo).when(r).body();
        return r;
    }

    private HttpClient httpCon(HttpResponse<String> resp) throws Exception {
        HttpClient http = mock(HttpClient.class);
        doReturn(resp).when(http).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        return http;
    }

    private RagResult llamarCon(HttpClient http) {
        return RagClaudeCaller.llamar(http, objectMapper, "key", "claude-test", 100,
            "system", List.of(), List.<ProductoContexto>of(), List.of());
    }

    @Test
    @DisplayName("Un solo bloque de texto llega completo")
    void unBloque() throws Exception {
        HttpClient http = httpCon(respuesta(200,
            "{\"content\":[{\"type\":\"text\",\"text\":\"Hola, bienvenida [OPTS:a,b]\"}]}"));

        RagResult r = llamarCon(http);
        assertThat(r.respuesta()).contains("Hola, bienvenida");
        assertThat(r.opts()).containsExactly("a", "b");
    }

    @Test
    @DisplayName("Dos bloques de texto se unen en orden y no se pierde el segundo")
    void dosBloques() throws Exception {
        HttpClient http = httpCon(respuesta(200,
            "{\"content\":[{\"type\":\"text\",\"text\":\"Primera parte\"},{\"type\":\"text\",\"text\":\" + segunda parte\"}]}"));

        RagResult r = llamarCon(http);
        assertThat(r.respuesta()).isEqualTo("Primera parte + segunda parte");
    }

    @Test
    @DisplayName("Un bloque de otro tipo antes del texto se ignora")
    void bloqueOtroTipoAntes() throws Exception {
        HttpClient http = httpCon(respuesta(200,
            "{\"content\":[{\"type\":\"tool_use\",\"id\":\"t1\",\"name\":\"x\",\"input\":{}},"
            + "{\"type\":\"text\",\"text\":\"Solo esto\"}]}"));

        RagResult r = llamarCon(http);
        assertThat(r.respuesta()).isEqualTo("Solo esto");
    }

    @Test
    @DisplayName("Sin bloques de texto devuelve fallback")
    void sinBloques() throws Exception {
        HttpClient http = httpCon(respuesta(200, "{\"content\":[]}"));

        RagResult r = llamarCon(http);
        assertThat(r).isEqualTo(RagResult.fallback());
    }

    @Test
    @DisplayName("Error 500 no arrastra el cuerpo del proveedor")
    void error500SinCuerpo() throws Exception {
        HttpClient http = httpCon(respuesta(500,
            "{\"error\":{\"type\":\"api_error\",\"message\":\"detalle interno del proveedor\"}}"));

        assertThatThrownBy(() -> llamarCon(http))
            .isInstanceOf(IntegracionExternaException.class)
            .hasMessage("Claude API HTTP 500")
            .hasMessageNotContaining("detalle interno del proveedor");
    }
}
