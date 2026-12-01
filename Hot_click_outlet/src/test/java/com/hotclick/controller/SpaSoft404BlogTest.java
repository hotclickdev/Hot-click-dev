package com.hotclick.controller;

import com.hotclick.controller.spa.SpaSeoSupport;
import com.hotclick.model.BlogEntrada;
import com.hotclick.repository.BlogEntradaRepository;
import com.hotclick.repository.TestimonioRepository;
import com.hotclick.service.contacto.ContactoTextoPublico;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** QA 2026-11-30: B5 (archivo inexistente bajo comodín), B6 (artículo inexistente) y M2 (blog vacío con noindex). */
@DisplayName("SPA: 404 reales y blog vacío sin indexar")
class SpaSoft404BlogTest {

    private static final String INDEX = """
        <html><head>
        <!-- HC_SEO_BLOCK_START -->
        <title>HOTCLICK</title>
        <meta name="robots" content="index, follow" />
        <link rel="canonical" href="https://hotclick.lat/" />
        <link rel="alternate" hreflang="es-CR" href="https://hotclick.lat/" />
        <meta property="og:url" content="https://hotclick.lat/" />
        <!-- HC_SEO_BLOCK_END -->
        </head><body><div id="root"></div></body></html>
        """;

    private SpaController controller;
    private BlogEntradaRepository blogRepo;

    @BeforeEach
    void setUp() {
        SpaSeoSupport seo = new SpaSeoSupport(mock(TestimonioRepository.class), mock(ContactoTextoPublico.class));
        ReflectionTestUtils.setField(seo, "appUrl", "https://hotclick.lat");
        blogRepo = mock(BlogEntradaRepository.class);
        controller = new SpaController();
        ReflectionTestUtils.setField(controller, "spaSeoSupport", seo);
        ReflectionTestUtils.setField(controller, "blogEntradaRepository", blogRepo);
        ReflectionTestUtils.setField(controller, "indexHtmlContent", INDEX);
    }

    @Test
    @DisplayName("/blog/no-existe → 404 con noindex y la SPA")
    void articuloInexistente_404() {
        when(blogRepo.findBySlug("no-existe")).thenReturn(Optional.empty());
        ResponseEntity<String> r = controller.blogPostPage("no-existe");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(r.getBody()).contains("content=\"noindex, follow\"").contains("id=\"root\"")
            .doesNotContain("content=\"index, follow\"");
    }

    @Test
    @DisplayName("artículo sin publicar → 404")
    void articuloSinPublicar_404() {
        BlogEntrada e = new BlogEntrada();
        e.setPublicado(false);
        e.setEstado(1);
        when(blogRepo.findBySlug("borrador")).thenReturn(Optional.of(e));
        assertThat(controller.blogPostPage("borrador").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("/blog sin artículos → 200 con noindex")
    void blogVacio_noindex() {
        when(blogRepo.findByPublicadoTrueAndEstadoOrderByFechaPublicacionDesc(1)).thenReturn(List.of());
        ResponseEntity<String> r = controller.blogPage();
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).contains("content=\"noindex, follow\"")
            .contains("<link rel=\"canonical\" href=\"https://hotclick.lat/blog\" />");
    }

    @Test
    @DisplayName("/blog con artículos → indexable con su canonical")
    void blogConArticulos_indexable() {
        when(blogRepo.findByPublicadoTrueAndEstadoOrderByFechaPublicacionDesc(1)).thenReturn(List.of(new BlogEntrada()));
        ResponseEntity<String> r = controller.blogPage();
        assertThat(r.getBody()).contains("content=\"index, follow\"").doesNotContain("noindex")
            .contains("<link rel=\"canonical\" href=\"https://hotclick.lat/blog\" />");
    }

    @ParameterizedTest(name = "{0} → 404")
    @ValueSource(strings = {"/pyme/recorrido.mp4", "/admin/foto.JPG", "/plataforma/x/estilos.css"})
    void archivoBajoComodin_404(String ruta) {
        assertThatThrownBy(() -> controller.spa(new MockHttpServletRequest("GET", ruta)))
            .isInstanceOf(NoResourceFoundException.class);
    }

    @ParameterizedTest(name = "{0} → SPA")
    @ValueSource(strings = {"/pyme/inicio", "/encargo/abc.def.ghi", "/admin"})
    void rutaDeLaSpa_forward(String ruta) throws Exception {
        assertThat(controller.spa(new MockHttpServletRequest("GET", ruta))).isEqualTo("forward:/index.html");
    }
}
