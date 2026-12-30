package com.hotclick.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Límite de peticiones y caché de configuración pública: los GET de solo lectura que devuelven lo mismo para
 * todos no dan 429 con ráfagas (IP compartida por CGNAT), salen con Cache-Control + ETag, y el límite estricto
 * de login y del resto de /api/public sigue activo. Cada test usa su propia IP.
 */
@DisplayName("Límite de peticiones y caché de configuración pública")
class RateLimitConfigPublicaTest extends BaseIntegrationTest {

    private static RequestPostProcessor desde(String ip) {
        return req -> { req.setRemoteAddr(ip); return req; };
    }

    private int status(MockHttpServletRequestBuilder b) throws Exception {
        return mockMvc.perform(b).andReturn().getResponse().getStatus();
    }

    private void ráfagaSin429(String ip, String url) throws Exception {
        for (int i = 0; i < 200; i++) {
            assertThat(status(get(url).with(desde(ip)))).as("%s intento %d", url, i + 1).isNotEqualTo(429);
        }
    }

    @Test
    @DisplayName("200 GET seguidos a la configuración pública no dan 429")
    void configPublica_rafagaNoDa429() throws Exception {
        ráfagaSin429("203.0.113.31", "/api/public/checkout-config");
        ráfagaSin429("203.0.113.32", "/api/public/envio/montos");
        ráfagaSin429("203.0.113.33", "/api/public/branding");
        ráfagaSin429("203.0.113.34", "/api/public/seo/provincias");
    }

    @Test
    @DisplayName("checkout-config sale con Cache-Control público corto y ETag; If-None-Match da 304")
    void checkoutConfig_cacheYEtag() throws Exception {
        var r = mockMvc.perform(get("/api/public/checkout-config").with(desde("203.0.113.35"))).andReturn().getResponse();
        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(r.getHeader("Cache-Control")).contains("max-age=30").contains("public");
        String etag = r.getHeader("ETag");
        assertThat(etag).isNotBlank();
        int s = status(get("/api/public/checkout-config").with(desde("203.0.113.35")).header("If-None-Match", etag));
        assertThat(s).isEqualTo(304);
    }

    @Test
    @DisplayName("El resto de /api/public sigue con su tope (60/min): el 61 da 429")
    void restoDePublic_sigueLimitado() throws Exception {
        String ip = "203.0.113.36";
        for (int i = 0; i < 60; i++) {
            assertThat(status(get("/api/public/ruta-no-exenta").with(desde(ip)))).as("intento %d", i + 1).isNotEqualTo(429);
        }
        assertThat(status(get("/api/public/ruta-no-exenta").with(desde(ip)))).isEqualTo(429);
    }

    @Test
    @DisplayName("Login sigue con su tope estricto: el 11 da 429")
    void login_sigueLimitado() throws Exception {
        String ip = "203.0.113.37";
        for (int i = 0; i < 10; i++) {
            int s = status(post("/api/auth/login").with(desde(ip)).contentType(MediaType.APPLICATION_JSON).content("{}"));
            assertThat(s).as("intento %d", i + 1).isNotEqualTo(429);
        }
        assertThat(status(post("/api/auth/login").with(desde(ip)).contentType(MediaType.APPLICATION_JSON).content("{}")))
            .isEqualTo(429);
    }
}
