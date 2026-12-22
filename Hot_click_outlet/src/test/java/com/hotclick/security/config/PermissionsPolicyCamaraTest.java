package com.hotclick.security.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/** QA 2026-12-22 (F3): la cámara cerrada para todos los orígenes impedía usar el escáner de la caja. */
@DisplayName("Permissions-Policy: cámara solo para el propio origen, sin relajar lo demás")
class PermissionsPolicyCamaraTest {

    @Test
    @DisplayName("Valor exacto: cámara y ubicación en self, micrófono cerrado; el resto de cabeceras no cambia")
    void valorExacto() {
        MockHttpServletResponse res = new MockHttpServletResponse();
        SecurityHeadersWriter.create("https://bucket.example").writeHeaders(new MockHttpServletRequest(), res);

        assertThat(res.getHeader("Permissions-Policy"))
            .isEqualTo("camera=(self), microphone=(), geolocation=(self)");
        assertThat(res.getHeader("Referrer-Policy")).isEqualTo("strict-origin-when-cross-origin");
        assertThat(res.getHeader("Cross-Origin-Opener-Policy")).isEqualTo("same-origin-allow-popups");
        assertThat(res.getHeader("Content-Security-Policy"))
            .contains("default-src 'self'").contains("frame-ancestors 'self'").contains("object-src 'none'");
    }
}
