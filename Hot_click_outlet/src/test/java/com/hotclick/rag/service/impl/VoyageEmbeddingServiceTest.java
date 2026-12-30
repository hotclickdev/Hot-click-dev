package com.hotclick.rag.service.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("VoyageEmbeddingService: input_type según sea indexación o consulta")
class VoyageEmbeddingServiceTest {

    private RestTemplate restTemplate;
    private VoyageEmbeddingService service;

    @BeforeEach
    void setUp() {
        restTemplate = mock(RestTemplate.class);
        service = new VoyageEmbeddingService();
        ReflectionTestUtils.setField(service, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(service, "apiKey", "clave-de-prueba");
        stubRespuestaOk(restTemplate);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void stubRespuestaOk(RestTemplate rt) {
        when(rt.exchange(any(URI.class), any(HttpMethod.class), any(HttpEntity.class),
                any(ParameterizedTypeReference.class)))
            .thenReturn((ResponseEntity) ResponseEntity.ok(
                Map.of("data", List.of(Map.of("embedding", List.of(0.5f, -0.25f))))));
    }

    @Test
    @DisplayName("generarEmbedding (indexador) manda input_type document")
    @SuppressWarnings("unchecked")
    void indexarMandaDocument() {
        float[] vector = service.generarEmbedding("Taza de barro pintada a mano");

        assertThat(vector).containsExactly(0.5f, -0.25f);
        Map<String, Object> body = cuerpoEnviado(restTemplate, 1);
        assertThat(body.get("input_type")).isEqualTo("document");
        assertThat(body.get("model")).isEqualTo("voyage-3-lite");
        assertThat(body.get("input")).isEqualTo(List.of("Taza de barro pintada a mano"));
    }

    @Test
    @DisplayName("generarEmbeddingConsulta (búsqueda) manda input_type query")
    @SuppressWarnings("unchecked")
    void consultaMandaQuery() {
        float[] vector = service.generarEmbeddingConsulta("taza de barro");

        assertThat(vector).containsExactly(0.5f, -0.25f);
        Map<String, Object> body = cuerpoEnviado(restTemplate, 1);
        assertThat(body.get("input_type")).isEqualTo("query");
        assertThat(body.get("input")).isEqualTo(List.of("taza de barro"));
    }

    @Test
    @DisplayName("Los reintentos compartidos conservan input_type query y devuelven el vector")
    @SuppressWarnings({"unchecked", "rawtypes"})
    void reintentoConservaInputType() {
        RestTemplate rt = mock(RestTemplate.class);
        ReflectionTestUtils.setField(service, "restTemplate", rt);
        when(rt.exchange(any(URI.class), any(HttpMethod.class), any(HttpEntity.class),
                any(ParameterizedTypeReference.class)))
            .thenThrow(new RuntimeException("fallo puntual"))
            .thenReturn((ResponseEntity) ResponseEntity.ok(
                Map.of("data", List.of(Map.of("embedding", List.of(0.5f, -0.25f))))));

        float[] vector = service.generarEmbeddingConsulta("taza de barro");

        assertThat(vector).containsExactly(0.5f, -0.25f);
        ArgumentCaptor<HttpEntity> cap = ArgumentCaptor.forClass(HttpEntity.class);
        verify(rt, times(2)).exchange(any(URI.class), any(HttpMethod.class), cap.capture(),
            any(ParameterizedTypeReference.class));
        assertThat(((Map<String, Object>) cap.getAllValues().get(0).getBody()).get("input_type"))
            .isEqualTo("query");
        assertThat(((Map<String, Object>) cap.getAllValues().get(1).getBody()).get("input_type"))
            .isEqualTo("query");
    }

    @Test
    @DisplayName("Sin api key no se llama a Voyage")
    void sinApiKeyNoLlama() {
        ReflectionTestUtils.setField(service, "apiKey", "  ");

        assertThatThrownBy(() -> service.generarEmbeddingConsulta("taza"))
            .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(restTemplate);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cuerpoEnviado(RestTemplate rt, int veces) {
        ArgumentCaptor<HttpEntity> cap = ArgumentCaptor.forClass(HttpEntity.class);
        verify(rt, times(veces)).exchange(any(URI.class), any(HttpMethod.class), cap.capture(),
            any(ParameterizedTypeReference.class));
        return (Map<String, Object>) cap.getValue().getBody();
    }
}
