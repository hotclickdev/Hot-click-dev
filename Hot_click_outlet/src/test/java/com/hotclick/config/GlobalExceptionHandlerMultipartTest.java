package com.hotclick.config;

import com.hotclick.dto.ResponseDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartException;

import static org.assertj.core.api.Assertions.assertThat;

/** QA R-026: subir sin archivo es error del cliente (400); solo el exceso de tamaño es 413. */
@DisplayName("GlobalExceptionHandler: multipart")
class GlobalExceptionHandlerMultipartTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("petición sin multipart / sin archivo → 400")
    void sinArchivo_badRequest() {
        ResponseEntity<ResponseDTO> r = handler.handleMultipart(new MultipartException("Current request is not a multipart request"));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("exceso de tamaño → 413 con el mensaje de 10 MB")
    void excesoDeTamano_413() {
        ResponseEntity<ResponseDTO> r = handler.handleMultipart(new MultipartException("Max upload size exceeded"));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(r.getBody().getMessage()).isEqualTo("La imagen no puede superar 10 MB");
    }
}
