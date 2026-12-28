package com.hotclick.security.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;



import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("[CSP] las fotos del bucket con ruta no quedan bloqueadas")
class CspFotosDelBucketTest {

    @Test
    void agregaLaBarraSoloCuandoHayRuta() {
        assertThat(SecurityHeadersWriter.fuenteCsp("https://almacen.example.com/mi-bucket"))
            .isEqualTo("https://almacen.example.com/mi-bucket/");
        assertThat(SecurityHeadersWriter.fuenteCsp("https://almacen.example.com/mi-bucket/"))
            .isEqualTo("https://almacen.example.com/mi-bucket/");
        assertThat(SecurityHeadersWriter.fuenteCsp("https://bucket.example.com"))
            .isEqualTo("https://bucket.example.com");
        assertThat(SecurityHeadersWriter.fuenteCsp(" ")).isEmpty();
    }

    @Test
    void laCabeceraPermiteTodoLoQueCuelgaDelBucket() {
        MockHttpServletResponse res = new MockHttpServletResponse();
        SecurityHeadersWriter.create("https://almacen.example.com/mi-bucket")
            .writeHeaders(new MockHttpServletRequest(), res);
        String csp = res.getHeader("Content-Security-Policy");
        assertThat(csp).contains("img-src 'self' data: blob: https://almacen.example.com/mi-bucket/ ");
        assertThat(csp).contains("connect-src 'self' https://almacen.example.com/mi-bucket/ ");
    }
}
