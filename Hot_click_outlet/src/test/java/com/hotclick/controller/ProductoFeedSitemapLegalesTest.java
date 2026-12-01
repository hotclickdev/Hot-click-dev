package com.hotclick.controller;

import com.hotclick.repository.BlogEntradaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.seo.SeoPublicoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** QA 2026-11-30, M9: las páginas legales son indexables y están en el sitemap (una sola señal, sin contradicción). */
@DisplayName("Sitemap y robots coherentes para las páginas legales")
class ProductoFeedSitemapLegalesTest {

    @Test
    @DisplayName("el sitemap lista terminos, privacidad, cookies, acuerdo, envios, devoluciones y ayuda")
    void sitemap_incluyeLegales() {
        ProductoRepository productos = mock(ProductoRepository.class);
        when(productos.findActivosVisibles()).thenReturn(List.of());
        BlogEntradaRepository blog = mock(BlogEntradaRepository.class);
        when(blog.findByPublicadoTrueAndEstadoOrderByFechaPublicacionDesc(1)).thenReturn(List.of());
        ProductoFeedController c = new ProductoFeedController();
        ReflectionTestUtils.setField(c, "productoRepository", productos);
        ReflectionTestUtils.setField(c, "blogEntradaRepository", blog);
        ReflectionTestUtils.setField(c, "seoPublicoService", mock(SeoPublicoService.class));
        ReflectionTestUtils.setField(c, "appUrl", "https://hotclick.lat");

        String xml = c.sitemap().getBody();

        assertThat(ProductoFeedController.PAGINAS_LEGALES)
            .contains("/terminos", "/privacidad", "/acuerdo-vendedores", "/envios", "/devoluciones", "/ayuda");
        for (String ruta : ProductoFeedController.PAGINAS_LEGALES) {
            assertThat(xml).contains("<loc>https://hotclick.lat" + ruta + "</loc>");
        }
    }

    @Test
    @DisplayName("ninguna página legal del sitemap dice noindex en el front")
    void legales_noDicenNoindex() throws Exception {
        Path pages = Path.of("frontend", "src", "pages");
        for (String archivo : List.of("TerminosPage.tsx", "PrivacidadPage.tsx", "CookiesPage.tsx",
                "AcuerdoVendedoresPage.tsx", "EnviosPage.tsx", "DevolucionesPage.tsx", "AyudaPage.tsx")) {
            String fuente = Files.readString(pages.resolve(archivo));
            assertThat(fuente).as(archivo).doesNotContain("noindex");
        }
    }
}
