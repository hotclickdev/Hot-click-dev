package com.hotclick.security.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/** {@code default-src} no limita a dónde puede enviarse un formulario: hace falta {@code form-action}. */
@DisplayName("CSP: destino de formularios")
class CspDestinoFormulariosTest {

    @Test
    @DisplayName("form-action solo permite el propio origen y el SDK de ONVO")
    void formularioSoloAlPropioOrigenYOnvo() {
        MockHttpServletResponse res = new MockHttpServletResponse();
        SecurityHeadersWriter.create("").writeHeaders(new MockHttpServletRequest(), res);

        String directiva = Arrays.stream(res.getHeader("Content-Security-Policy").split(";"))
            .map(String::trim)
            .filter(d -> d.startsWith("form-action "))
            .findFirst()
            .orElse("");

        assertThat(directiva).isEqualTo("form-action 'self' " + SecurityHeadersWriter.ONVO_SDK_ORIGIN);
    }
}
