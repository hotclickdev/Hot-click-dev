package com.hotclick.controller;

import com.hotclick.controller.spa.SpaSeoSupport;
import com.hotclick.repository.TestimonioRepository;
import com.hotclick.service.contacto.ContactoTextoPublico;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.bind.annotation.GetMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("/marca/{id}: la SPA con noindex y sin canonical propio")
class SpaMarcaPaginaTest {

    private static final String INDEX = """
        <html><head>
        <!-- HC_SEO_BLOCK_START -->
        <title>HOTCLICK</title>
        <link rel="canonical" href="https://hotclick.lat/" />
        <!-- HC_SEO_BLOCK_END -->
        </head><body><div id="root"></div></body></html>
        """;

    @Test
    void sirveLaSpaConNoindexYSinCanonicalPropio() {
        SpaSeoSupport seo = new SpaSeoSupport(mock(TestimonioRepository.class), mock(ContactoTextoPublico.class));
        ReflectionTestUtils.setField(seo, "appUrl", "https://hotclick.lat");
        SpaController controller = new SpaController();
        ReflectionTestUtils.setField(controller, "spaSeoSupport", seo);
        ReflectionTestUtils.setField(controller, "indexHtmlContent", INDEX);
        ResponseEntity<String> r = controller.marcaPage("42");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).contains("noindex");
        assertThat(r.getBody()).contains("content=\"noindex, follow\"");
        assertThat(r.getBody()).contains("<link rel=\"canonical\" href=\"https://hotclick.lat/categorias\" />");
        assertThat(r.getBody()).doesNotContain("/marca/42");
    }

    @Test
    void laRutaSoloAceptaIdsNumericos() throws Exception {
        var m = SpaController.class.getMethod("marcaPage", String.class);
        assertThat(m.getAnnotation(GetMapping.class).value()).containsExactly("/marca/{id:\\d{1,18}}");
    }
}
