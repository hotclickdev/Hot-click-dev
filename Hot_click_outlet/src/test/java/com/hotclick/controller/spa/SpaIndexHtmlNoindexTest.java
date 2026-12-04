package com.hotclick.controller.spa;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** QA 2026-11-30 (B2): la 404 de visitante tenía "noindex" e "index" a la vez. */
@DisplayName("404 de visitante: un solo robots, noindex")
class SpaIndexHtmlNoindexTest {

    @Test
    void reemplazaElRobotsDelBloque() {
        String html = "<!doctype html>\n<html><head>\n    <meta charset=\"UTF-8\" />\n"
            + "    <!-- HC_SEO_BLOCK_START -->\n"
            + "    <meta name=\"robots\" content=\"index, follow, max-snippet:-1\" />\r\n"
            + "    <link rel=\"canonical\" href=\"https://hotclick.lat/\" />\n"
            + "    <!-- HC_SEO_BLOCK_END -->\n</head><body></body></html>";
        String salida = SpaIndexHtml.conNoindex(html);
        assertThat(salida.split("name=\"robots\"", -1)).hasSize(2);
        assertThat(salida).contains("<meta name=\"robots\" content=\"noindex, follow\" />")
            .doesNotContain("index, follow, max-snippet")
            .contains("<link rel=\"canonical\" href=\"https://hotclick.lat/\" />");
    }
}
