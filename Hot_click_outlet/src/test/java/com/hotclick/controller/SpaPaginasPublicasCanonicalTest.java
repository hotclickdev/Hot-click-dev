package com.hotclick.controller;

import com.hotclick.controller.spa.SpaSeoSupport;
import com.hotclick.repository.TestimonioRepository;
import com.hotclick.service.contacto.ContactoTextoPublico;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** QA 2026-11-30 (B2): las páginas públicas servían el canonical de la home; ahora cada una trae el de su ruta. */
@DisplayName("Páginas públicas: canonical, og:url y hreflang de su ruta en el HTML inicial")
class SpaPaginasPublicasCanonicalTest {

    private static final String INDEX = """
        <html><head>
        <!-- HC_SEO_BLOCK_START -->
        <title>HOTCLICK — Tienda en línea para comprar en Costa Rica</title>
        <meta name="robots" content="index, follow" />
        <link rel="canonical" href="https://hotclick.lat/" />
        <link rel="alternate" hreflang="es-CR" href="https://hotclick.lat/" />
        <link rel="alternate" hreflang="x-default" href="https://hotclick.lat/" />
        <meta property="og:url" content="https://hotclick.lat/" />
        <!-- HC_SEO_BLOCK_END -->
        <link rel="canonical" href="https://fuera-del-bloque/" />
        </head><body><div id="root"></div></body></html>
        """;

    private SpaController controller;

    @BeforeEach
    void setUp() {
        SpaSeoSupport seo = new SpaSeoSupport(mock(TestimonioRepository.class), mock(ContactoTextoPublico.class));
        ReflectionTestUtils.setField(seo, "appUrl", "https://hotclick.lat");
        controller = new SpaController();
        ReflectionTestUtils.setField(controller, "spaSeoSupport", seo);
        ReflectionTestUtils.setField(controller, "indexHtmlContent", INDEX);
    }

    private ResponseEntity<String> pedir(String ruta) {
        return controller.paginaPublica(new MockHttpServletRequest("GET", ruta));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/productos", "/blog", "/terminos", "/privacidad", "/nosotros", "/acuerdo-vendedores"})
    void cadaRutaTraeSuCanonical(String ruta) {
        ResponseEntity<String> r = pedir(ruta);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        String body = r.getBody();
        String url = "https://hotclick.lat" + ruta;
        assertThat(body).contains("<link rel=\"canonical\" href=\"" + url + "\" />")
            .contains("<meta property=\"og:url\" content=\"" + url + "\" />")
            .contains("<link rel=\"alternate\" hreflang=\"es-CR\" href=\"" + url + "\" />")
            // x-default sigue en la home y lo de fuera del bloque no se toca
            .contains("<link rel=\"alternate\" hreflang=\"x-default\" href=\"https://hotclick.lat/\" />")
            .contains("<link rel=\"canonical\" href=\"https://fuera-del-bloque/\" />")
            .doesNotContain("<link rel=\"canonical\" href=\"https://hotclick.lat/\" />");
        assertThat(body.split("<meta name=\"robots\"", -1)).hasSize(2);
        assertThat(body).contains("id=\"root\"");
    }

    @ParameterizedTest(name = "{0} queda igual")
    @ValueSource(strings = {"/blog/\"><script>", "/Productos"})
    void rutaRaraNoSeInyecta(String ruta) {
        assertThat(pedir(ruta).getBody()).isEqualTo(INDEX);
    }
}
