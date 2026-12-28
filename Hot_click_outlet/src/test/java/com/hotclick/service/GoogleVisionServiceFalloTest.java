package com.hotclick.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** QA 2026-12-22 (F4): un fallo del proveedor se confundía con «no reconoció nada». */
@DisplayName("Google Vision: fallo del proveedor distinto de foto sin etiquetas")
class GoogleVisionServiceFalloTest {

    private MockRestServiceServer servidor;
    private GoogleVisionService vision;

    @BeforeEach
    void preparar() {
        RestTemplate rest = new RestTemplate();
        servidor = MockRestServiceServer.createServer(rest);
        vision = new GoogleVisionService(rest);
        ReflectionTestUtils.setField(vision, "apiKey", "clave-de-prueba");
    }

    private GoogleVisionService.VisionResult responde(String json) {
        servidor.expect(requestTo(startsWith("https://vision.googleapis.com/")))
            .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
        return vision.analizar("AAAA");
    }

    @Test
    @DisplayName("403 del proveedor: fallo")
    void http403() {
        servidor.expect(requestTo(startsWith("https://vision.googleapis.com/")))
            .andRespond(withStatus(HttpStatus.FORBIDDEN));
        assertThat(vision.analizar("AAAA").fallo).isTrue();
    }

    @Test
    @DisplayName("200 con error adentro, o sin respuestas: fallo")
    void http200ConError() {
        assertThat(responde("{\"responses\":[{\"error\":{\"code\":7,\"message\":\"x\"}}]}").fallo).isTrue();
        servidor.reset();
        assertThat(responde("{}").fallo).isTrue();
    }

    @Test
    @DisplayName("200 sin etiquetas o con etiquetas: no es fallo")
    void http200Normal() {
        assertThat(responde("{\"responses\":[{}]}").fallo).isFalse();
        servidor.reset();
        var r = responde("{\"responses\":[{\"labelAnnotations\":[{\"description\":\"Chair\",\"score\":0.9}]}]}");
        assertThat(r.fallo).isFalse();
        assertThat(r.labelsFisicos).containsExactly("Chair");
    }

    @Test
    @DisplayName("La llave va en el encabezado y la dirección no lleva parámetros")
    void encabezadoSinQuery() {
        servidor.expect(requestTo("https://vision.googleapis.com/v1/images:annotate"))
            .andExpect(header("x-goog-api-key", "clave-de-prueba"))
            .andExpect(request -> assertThat(request.getURI().getQuery()).isNull())
            .andRespond(withSuccess("{\"responses\":[{}]}", MediaType.APPLICATION_JSON));
        vision.analizar("AAAA");
        servidor.verify();
        servidor.reset();
        servidor.expect(requestTo("https://vision.googleapis.com/v1/images:annotate"))
            .andExpect(header("x-goog-api-key", "clave-de-prueba"))
            .andExpect(request -> assertThat(request.getURI().getQuery()).isNull())
            .andRespond(withSuccess("{\"responses\":[{}]}", MediaType.APPLICATION_JSON));
        assertThat(vision.extraerTextoOcr("AAAA")).isEmpty();
        servidor.verify();
    }

    @Test
    @DisplayName("Sin clave no es fallo del proveedor: la pantalla ya lo trata como no disponible")
    void sinClave() {
        ReflectionTestUtils.setField(vision, "apiKey", "");
        assertThat(vision.analizar("AAAA").fallo).isFalse();
    }
}
