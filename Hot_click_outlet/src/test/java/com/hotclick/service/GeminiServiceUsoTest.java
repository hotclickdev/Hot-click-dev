package com.hotclick.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.hotclick.service.ai.ClaudeUsoRegistrador;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** La ficha por foto registra sus tokens al negocio. Claude simulado. */
class GeminiServiceUsoTest {

    @Test
    void registraElConsumoAlNegocioAunqueLaRespuestaNoSirva() {
        RestTemplate claude = mock(RestTemplate.class);
        ClaudeUsoRegistrador registrador = mock(ClaudeUsoRegistrador.class);
        GeminiService servicio = new GeminiService();
        ReflectionTestUtils.setField(servicio, "apiKey", "clave-de-prueba");
        ReflectionTestUtils.setField(servicio, "restTemplate", claude);
        ReflectionTestUtils.setField(servicio, "usoRegistrador", registrador);
        when(claude.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(Map.class)))
            .thenReturn(ResponseEntity.ok(Map.of(
                "content", List.of(Map.of("type", "text", "text", "no es json")),
                "usage", Map.of("input_tokens", 900, "output_tokens", 50))));

        assertThat(servicio.analizarProducto(List.of("aW1n"), 7L)).isNull();

        ArgumentCaptor<JsonNode> usage = ArgumentCaptor.forClass(JsonNode.class);
        verify(registrador).registrar(eq(7L), usage.capture());
        assertThat(usage.getValue().path("input_tokens").asInt()).isEqualTo(900);
        assertThat(usage.getValue().path("output_tokens").asInt()).isEqualTo(50);
    }

    @Test
    void propagaLaCaidaDelProveedorParaQueSeDevuelvaElCupo() {
        RestTemplate claude = mock(RestTemplate.class);
        GeminiService servicio = new GeminiService();
        ReflectionTestUtils.setField(servicio, "apiKey", "clave-de-prueba");
        ReflectionTestUtils.setField(servicio, "restTemplate", claude);
        ReflectionTestUtils.setField(servicio, "usoRegistrador", mock(ClaudeUsoRegistrador.class));
        when(claude.exchange(any(URI.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(Map.class)))
            .thenThrow(new IllegalStateException("caído"));

        assertThat(servicio.estaConfigurada()).isTrue();
        assertThatThrownBy(() -> servicio.analizarProducto(List.of("aW1n"), 7L))
            .isInstanceOf(IllegalStateException.class);
    }
}
