package com.hotclick.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeout;

/** Un texto numerico gigante se rechaza sin convertirlo (evita consumo de CPU). */
class EnteroProductoTextoLargoTest {

    private final ObjectMapper om = new ObjectMapper();

    @Test
    void textoNumericoEnormeSeRechazaRapido() {
        String enorme = "9".repeat(100_000);
        String json = "{\"nombre\":\"x\",\"stockActual\":\"" + enorme + "\"}";
        assertTimeout(Duration.ofMillis(500), () ->
            assertThatThrownBy(() -> om.readValue(json, ProductoRequestDTO.class))
                .isInstanceOf(InvalidFormatException.class));
    }

    @Test
    void textoNumericoNormalSigueFuncionando() throws Exception {
        ProductoRequestDTO dto = om.readValue("{\"nombre\":\"x\",\"stockActual\":\"12\"}", ProductoRequestDTO.class);
        assertThat(dto.getStockActual()).isEqualTo(12);
    }
}
