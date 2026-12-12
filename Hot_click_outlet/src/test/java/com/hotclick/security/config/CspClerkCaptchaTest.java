package com.hotclick.security.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regresión (QA 2026-12-11, H-42): «Entrar con Google» se quedaba en «Verificando identidad…» porque la CSP
 * bloqueaba el CAPTCHA de Cloudflare que Clerk carga con la protección contra bots activa.
 */
@DisplayName("CSP permite el CAPTCHA de Clerk (Cloudflare) y sus hosts de protección")
class CspClerkCaptchaTest {

    private static final String CLOUDFLARE = "https://challenges.cloudflare.com";
    private static final String PROTECT = "https://*.protect.clerk.com";

    private static String directiva(String csp, String nombre) {
        for (String d : csp.split(";")) {
            if (d.trim().startsWith(nombre + " ")) return d.trim();
        }
        return "";
    }

    private static String csp() {
        MockHttpServletResponse res = new MockHttpServletResponse();
        SecurityHeadersWriter.create("https://bucket.example").writeHeaders(new MockHttpServletRequest(), res);
        return res.getHeader("Content-Security-Policy");
    }

    @Test
    @DisplayName("script-src, script-src-elem y frame-src incluyen challenges.cloudflare.com")
    void cloudflarePermitido() {
        String csp = csp();
        assertThat(directiva(csp, "script-src").split(" ")).contains(CLOUDFLARE);
        assertThat(directiva(csp, "script-src-elem").split(" ")).contains(CLOUDFLARE);
        assertThat(directiva(csp, "frame-src").split(" ")).contains(CLOUDFLARE);
    }

    @Test
    @DisplayName("Hosts de protección de Clerk en script, frame y connect (connect con puerto comodín)")
    void protectClerkPermitido() {
        String csp = csp();
        assertThat(directiva(csp, "script-src").split(" ")).contains(PROTECT);
        assertThat(directiva(csp, "script-src-elem").split(" ")).contains(PROTECT);
        assertThat(directiva(csp, "frame-src").split(" ")).contains(PROTECT);
        assertThat(directiva(csp, "connect-src").split(" ")).contains("https://*.protect.clerk.com:*");
    }

    @Test
    @DisplayName("Mínimo privilegio: Cloudflare no se abre en connect-src ni en default-src, sin unsafe-inline/eval en scripts")
    void minimo() {
        String csp = csp();
        assertThat(directiva(csp, "connect-src")).doesNotContain("cloudflare");
        assertThat(directiva(csp, "default-src")).isEqualTo("default-src 'self'");
        assertThat(directiva(csp, "script-src")).doesNotContain("unsafe-inline").doesNotContain("unsafe-eval");
        assertThat(csp).doesNotContain("*.cloudflare.com");
    }
}
