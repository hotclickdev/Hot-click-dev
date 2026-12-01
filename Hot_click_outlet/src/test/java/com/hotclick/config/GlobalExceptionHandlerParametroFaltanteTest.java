package com.hotclick.config;

import com.hotclick.dto.ResponseDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;

import static org.assertj.core.api.Assertions.assertThat;

/** QA 2026-11-30, B9: un parámetro obligatorio que falta es error del cliente (400), no del servidor (500). */
@DisplayName("GlobalExceptionHandler — parámetro faltante")
class GlobalExceptionHandlerParametroFaltanteTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("?q ausente → 400 con el nombre del parámetro y sin detalles internos")
    void parametroFaltante_badRequest() {
        ResponseEntity<ResponseDTO> resp =
                handler.handleMissingParam(new MissingServletRequestParameterException("q", "String"));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().isSuccess()).isFalse();
        assertThat(resp.getBody().getMessage()).isEqualTo("Falta el parámetro obligatorio: q");
    }
}
