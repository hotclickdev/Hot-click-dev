package com.hotclick.service.incident;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("IncidentClaudeClient — registro del error del proveedor (solo error.type)")
class IncidentClaudeClientErrorTest {

    private final ObjectMapper om = new ObjectMapper();
    private final com.hotclick.service.AiQuotaService quota = org.mockito.Mockito.mock(com.hotclick.service.AiQuotaService.class);
    private final com.hotclick.service.ai.ClaudeUsoRegistrador registrador = new com.hotclick.service.ai.ClaudeUsoRegistrador(quota);

    private String tipo(String cuerpo) {
        return new IncidentClaudeClient(om, registrador).tipoErrorProveedor(cuerpo);
    }

    @Test
    @DisplayName("JSON normal: devuelve solo error.type, nunca el cuerpo ni error.message")
    void jsonNormal() {
        assertThat(tipo("{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\","
            + "\"message\":\"mensaje largo que no se registra\"}}")).isEqualTo("invalid_request_error");
    }

    @Test
    @DisplayName("JSON sin error.type: «desconocido»")
    void jsonSinTipo() {
        assertThat(tipo("{\"error\":{\"message\":\"credencial invalida\"}}")).isEqualTo("desconocido");
    }

    @Test
    @DisplayName("Texto plano: «desconocido» y no lanza")
    void textoPlano() {
        assertThat(tipo("<html>502 Bad Gateway: el cuerpo nunca entra al registro</html>"))
            .isEqualTo("desconocido");
    }

    @Test
    @DisplayName("Cuerpo vacío: «desconocido» y no lanza")
    void cuerpoVacio() {
        assertThat(tipo("")).isEqualTo("desconocido");
    }

    @Test
    @DisplayName("Tipo muy largo: se recorta a 60 y solo letras, números, guion y guion bajo")
    void tipoMuyLargo() {
        String cuerpo = "{\"error\":{\"type\":\"overloaded_ééé" + "x".repeat(60) + "\"}}";
        assertThat(tipo(cuerpo)).isEqualTo("overloaded_" + "x".repeat(49));
    }
}
