package com.hotclick.controller;

import com.hotclick.model.Producto;
import com.hotclick.repository.BlogEntradaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.seo.SeoPublicoService;
import com.hotclick.service.contacto.ContactoTextoPublico;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Sitemap y feed leen el catálogo una vez cada 10 minutos; el respaldo por error nunca se cachea. */
@DisplayName("Sitemap y feed se sirven de caché")
class ProductoFeedCacheTest {

    private static ProductoFeedController controller(ProductoRepository productos,
                                                     BlogEntradaRepository blog,
                                                     SeoPublicoService seo,
                                                     ContactoTextoPublico contacto) {
        ProductoFeedController c = new ProductoFeedController();
        ReflectionTestUtils.setField(c, "productoRepository", productos);
        ReflectionTestUtils.setField(c, "blogEntradaRepository", blog);
        ReflectionTestUtils.setField(c, "seoPublicoService", seo);
        ReflectionTestUtils.setField(c, "contactoTexto", contacto);
        ReflectionTestUtils.setField(c, "appUrl", "https://hotclick.lat");
        return c;
    }

    private static ContactoTextoPublico contactoTextoPassthrough() {
        ContactoTextoPublico contacto = mock(ContactoTextoPublico.class);
        when(contacto.texto(any(), anyString())).thenAnswer(inv -> inv.getArgument(1));
        return contacto;
    }

    private static Producto producto() {
        Producto p = new Producto();
        p.setId(7L);
        p.setNombreProducto("Café molido");
        p.setPrecioVenta(5000);
        return p;
    }

    @Test
    @DisplayName("dos visitas seguidas hacen una sola lectura del catálogo")
    void dosVisitasSeguidas_hacenUnaSolaLecturaDelCatalogo() {
        ProductoRepository productos = mock(ProductoRepository.class);
        when(productos.findActivosVisibles()).thenReturn(List.of());
        when(productos.findParaFeed()).thenReturn(List.of(producto()));
        BlogEntradaRepository blog = mock(BlogEntradaRepository.class);
        when(blog.findByPublicadoTrueAndEstadoOrderByFechaPublicacionDesc(1)).thenReturn(List.of());
        SeoPublicoService seo = mock(SeoPublicoService.class);
        when(seo.rutasSitemap()).thenReturn(List.of());

        ProductoFeedController c = controller(productos, blog, seo, contactoTextoPassthrough());

        c.sitemap();
        c.sitemap();
        c.shoppingFeed();
        c.shoppingFeed();

        verify(productos, times(1)).findActivosVisibles();
        verify(productos, times(1)).findParaFeed();
        verify(blog, times(1)).findByPublicadoTrueAndEstadoOrderByFechaPublicacionDesc(1);
    }

    @Test
    @DisplayName("un error no queda guardado: la siguiente visita vuelve a intentar")
    void unError_noQuedaGuardado_laSiguienteVisitaVuelveAIntentar() {
        ProductoRepository productos = mock(ProductoRepository.class);
        when(productos.findActivosVisibles()).thenThrow(new IllegalStateException("db caída"));
        BlogEntradaRepository blog = mock(BlogEntradaRepository.class);
        when(blog.findByPublicadoTrueAndEstadoOrderByFechaPublicacionDesc(1)).thenReturn(List.of());
        SeoPublicoService seo = mock(SeoPublicoService.class);
        when(seo.rutasSitemap()).thenReturn(List.of());

        ProductoFeedController c = controller(productos, blog, seo, contactoTextoPassthrough());

        String primerRespaldo = c.sitemap().getBody();
        String segundoRespaldo = c.sitemap().getBody();

        assertThat(primerRespaldo).doesNotContain("/nosotros");
        assertThat(segundoRespaldo).doesNotContain("/nosotros");
        verify(productos, times(2)).findActivosVisibles();

        doReturn(List.of()).when(productos).findActivosVisibles();
        assertThat(c.sitemap().getBody()).contains("/nosotros");
        verify(productos, times(3)).findActivosVisibles();

        when(productos.findParaFeed()).thenThrow(new IllegalStateException("db caída"));
        assertThatThrownBy(c::shoppingFeed).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(c::shoppingFeed).isInstanceOf(IllegalStateException.class);
        verify(productos, times(2)).findParaFeed();

        doReturn(List.of(producto())).when(productos).findParaFeed();
        assertThat(c.shoppingFeed().getBody()).contains("<g:id>7</g:id>");
        verify(productos, times(3)).findParaFeed();
    }
}
