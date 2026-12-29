package com.hotclick.security.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityHeadersWriterTest {

    private static final String CSP_ESTRICTA = "default-src 'none'";

    @Test
    void respetaCspExistente() {
        MockHttpServletResponse res = new MockHttpServletResponse();
        res.setHeader("Content-Security-Policy", CSP_ESTRICTA);
        SecurityHeadersWriter.create("https://bucket.example.com").writeHeaders(
            new MockHttpServletRequest(), res);
        assertEquals(CSP_ESTRICTA, res.getHeader("Content-Security-Policy"));
    }

    @Test
    void escribeCspCompletaConPosthog() {
        MockHttpServletResponse res = new MockHttpServletResponse();
        SecurityHeadersWriter.create("https://bucket.example.com").writeHeaders(
            new MockHttpServletRequest(), res);
        String csp = res.getHeader("Content-Security-Policy");
        String directivaScriptSrc = java.util.Arrays.stream(csp.split(";"))
            .map(String::trim)
            .filter(d -> d.startsWith("script-src "))
            .findFirst()
            .orElse("");
        assertTrue(directivaScriptSrc.contains("https://us-assets.i.posthog.com"));
        assertTrue(csp.contains("script-src-elem"));
    }
}

