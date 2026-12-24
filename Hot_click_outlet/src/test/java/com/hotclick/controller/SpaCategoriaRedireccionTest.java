package com.hotclick.controller;

import com.hotclick.controller.spa.SpaSeoSupport;
import com.hotclick.dto.CategoriaConProductosDTO;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.TestimonioRepository;
import com.hotclick.service.contacto.ContactoTextoPublico;
import com.hotclick.service.producto.CategoriaCatalogoQueries;
import com.hotclick.service.producto.CategoriaPublicaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("/categoria/{slug} y redirecciones del catálogo viejo")
class SpaCategoriaRedireccionTest {

    private static final String INDEX = """
        <html><head>
        <!-- HC_SEO_BLOCK_START -->
        <title>HOTCLICK</title>
        <link rel="canonical" href="https://hotclick.lat/" />
        <!-- HC_SEO_BLOCK_END -->
        </head><body><div id="root"></div></body></html>
        """;

    private final CategoriaRepository categorias = mock(CategoriaRepository.class);
    private SpaController controller;

    @BeforeEach
    void setUp() {
        CategoriaCatalogoQueries queries = mock(CategoriaCatalogoQueries.class);
        when(queries.categoriasConProductos()).thenReturn(List.of(
            new CategoriaConProductosDTO(7L, "Ropa y Calzado", 12, null, "ropa-y-calzado", 3)));
        SpaSeoSupport seo = new SpaSeoSupport(mock(TestimonioRepository.class), mock(ContactoTextoPublico.class));
        ReflectionTestUtils.setField(seo, "appUrl", "https://hotclick.lat");
        controller = new SpaController();
        ReflectionTestUtils.setField(controller, "spaSeoSupport", seo);
        ReflectionTestUtils.setField(controller, "indexHtmlContent", INDEX);
        ReflectionTestUtils.setField(controller, "categoriaPublicaService", new CategoriaPublicaService(queries, categorias));
    }

    private ResponseEntity<String> productos(String query) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/productos");
        for (String par : query.split("&")) {
            int igual = par.indexOf('=');
            if (igual > 0) request.addParameter(par.substring(0, igual), par.substring(igual + 1));
        }
        return controller.catalogoPage(request);
    }

    @ParameterizedTest(name = "/productos?{0} -> {1}")
    @CsvSource({
        "'',/categorias",
        "page=2&sort=price_asc,/categorias",
        "cat=7,/categoria/ropa-y-calzado",
        "categoria=ropa-y-calzado,/categoria/ropa-y-calzado",
        "categoria=Ropa y Calzado,/categoria/ropa-y-calzado",
        "cat=7&utm_source=ig,/categoria/ropa-y-calzado?utm_source=ig",
        "search=,/categorias",
    })
    void saltoPermanenteDeUnSoloPaso(String query, String destino) {
        ResponseEntity<String> r = productos(query);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.MOVED_PERMANENTLY);
        assertThat(r.getHeaders().getFirst("Location")).isEqualTo(destino);
    }

    @Test
    void categoriaDesconocidaVaACategoriasSinSerPermanente() {
        ResponseEntity<String> r = productos("cat=999");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.FOUND);
        assertThat(r.getHeaders().getFirst("Location")).isEqualTo("/categorias");
    }

    @Test
    void losParametrosQueViajanSalenCodificados() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/productos");
        request.addParameter("ref", "a b&c\r\nX: 1");
        assertThat(controller.catalogoPage(request).getHeaders().getFirst("Location"))
            .isEqualTo("/categorias?ref=a%20b%26c%0D%0AX%3A%201");
    }

    @ParameterizedTest(name = "/productos?{0} sigue mostrando resultados")
    @ValueSource(strings = {"search=taza", "q=taza", "search=taza&cat=7", "marcaId=3", "ai=1", "sort=para_vos"})
    void laBusquedaNoRedirige(String query) {
        assertThat(productos(query).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void laPaginaDeUnaMarcaTraeSuCanonicalIndexable() {
        String body = productos("marcaId=3").getBody();
        assertThat(body)
            .contains("<link rel=\"canonical\" href=\"https://hotclick.lat/productos?marcaId=3\" />")
            .contains("content=\"index, follow\"");
    }

    @ParameterizedTest(name = "/productos?{0} sale con noindex y canonical a /categorias")
    @ValueSource(strings = {"search=taza", "marcaId=3&search=taza", "marcas=3,4", "marcaId=abc", "ai=1", "sort=para_vos"})
    void lasBusquedasSalenConNoindex(String query) {
        assertThat(productos(query).getBody())
            .contains("<link rel=\"canonical\" href=\"https://hotclick.lat/categorias\" />")
            .contains("content=\"noindex, follow\"");
    }

    @Test
    void laCategoriaTraeSuCanonicalYSusMigas() {
        ResponseEntity<String> r = controller.categoriaPage("ropa-y-calzado");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody())
            .contains("<link rel=\"canonical\" href=\"https://hotclick.lat/categoria/ropa-y-calzado\" />")
            .contains("Ropa y Calzado en Costa Rica")
            .contains("index, follow")
            .contains("https://hotclick.lat/categorias");
    }

    @Test
    void categoriaGlobalVaciaSaleConNoindex() {
        when(categorias.findBySlug("mascotas")).thenReturn(Optional.of(categoria("Mascotas", null)));
        ResponseEntity<String> r = controller.categoriaPage("mascotas");
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody()).contains("noindex, follow");
    }

    @Test
    void categoriaPrivadaDeUnNegocioSinProductosPublicosEs404() {
        when(categorias.findBySlug("interna")).thenReturn(Optional.of(categoria("Interna", new Empresa())));
        assertThat(controller.categoriaPage("interna").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-existe", "\"><script>"})
    void slugInexistenteEs404(String slug) {
        when(categorias.findBySlug(slug)).thenReturn(Optional.empty());
        ResponseEntity<String> r = controller.categoriaPage(slug);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(r.getBody()).contains("noindex").doesNotContain("<script>");
    }

    private static Categoria categoria(String nombre, Empresa empresa) {
        Categoria c = new Categoria();
        c.setNombreCategoria(nombre);
        c.setEmpresa(empresa);
        return c;
    }
}
