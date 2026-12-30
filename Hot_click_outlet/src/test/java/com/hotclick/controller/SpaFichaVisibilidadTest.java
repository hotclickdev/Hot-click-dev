package com.hotclick.controller;

import com.hotclick.controller.spa.SpaSeoSupport;
import com.hotclick.model.Producto;
import com.hotclick.repository.ProductoRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("La ficha HTML de producto usa el mismo criterio de visibilidad que el catalogo publico")
class SpaFichaVisibilidadTest {

    private final ProductoRepository repo = mock(ProductoRepository.class);
    private final SpaSeoSupport seo = mock(SpaSeoSupport.class);
    private final SpaController controller = new SpaController();

    SpaFichaVisibilidadTest() {
        ReflectionTestUtils.setField(controller, "productoRepository", repo);
        ReflectionTestUtils.setField(controller, "spaSeoSupport", seo);
        ReflectionTestUtils.setField(controller, "indexHtmlContent", "<html>base</html>");
    }

    private Producto producto() {
        Producto p = new Producto();
        p.setId(7L);
        p.setEstado(1);
        when(repo.findById(7L)).thenReturn(Optional.of(p));
        return p;
    }

    @Test
    void noInyectaMetaSiNoEsPublicable() {
        producto();
        when(repo.esPublicable(7L)).thenReturn(false);

        ResponseEntity<String> resp = controller.productPage("7");

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        verify(seo, never()).injectProductMeta(any(), any());
    }

    @Test
    void inyectaMetaSiEsPublicable() {
        Producto p = producto();
        when(repo.esPublicable(7L)).thenReturn(true);
        when(seo.injectProductMeta("<html>base</html>", p)).thenReturn("<html>injected</html>");

        ResponseEntity<String> resp = controller.productPage("7");

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).contains("injected");
    }
}
