package com.hotclick.service.producto;

import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** VIS-3b/3c: destacados, carrusel y recomendaciones usan el filtro del catálogo público. */
class CatalogoPublicoVis3Test {

    private static Producto prod(boolean visible, String estadoEmpresa, boolean empresaVisible) {
        Empresa e = new Empresa();
        e.setEstadoEmpresa(estadoEmpresa);
        e.setVisibilidadPublica(empresaVisible);
        Producto p = new Producto();
        p.setVisibleCatalogo(visible);
        p.setEmpresa(e);
        return p;
    }

    @Test
    void recomendacionesSoloProductosPublicos() {
        assertThat(ProductoCatalogQueries.esPublico(prod(true, "ACTIVO", true))).isTrue();
        assertThat(ProductoCatalogQueries.esPublico(prod(false, "ACTIVO", true))).isFalse();
        assertThat(ProductoCatalogQueries.esPublico(prod(true, "PENDIENTE", true))).isFalse();
        assertThat(ProductoCatalogQueries.esPublico(prod(true, "ACTIVO", false))).isFalse();
        assertThat(ProductoCatalogQueries.esPublico(new Producto())).isFalse();
        Producto sinMembresia = prod(true, "ACTIVO", true);
        sinMembresia.getEmpresa().setEstadoPlan(com.hotclick.utils.Constants.ESTADO_PLAN_REQUIERE_MEMBRESIA);
        assertThat(ProductoCatalogQueries.esPublico(sinMembresia)).isFalse();
    }

    @Test
    void recomendacionesBaseNoPublicaListaVaciaSinConsultar() {
        for (Producto base : List.of(invisible(), vendido(), negocioNoVisible())) {
            ProductoRepository repo = mock(ProductoRepository.class);
            when(repo.findById(5L)).thenReturn(Optional.of(base));
            assertThat(queries(repo).getRecomendaciones(5L, 4)).as("base " + base.getId()).isEmpty();
            verify(repo, never()).findByEstadoAndStockActualGreaterThan(any(), any(), any());
            verify(repo, never()).findByCategoriaIdAndEstadoAndStockActualGreaterThan(any(), any(), any(), any());
        }
    }

    @Test
    void recomendacionesBasePublicaConservaListado() {
        ProductoRepository repo = mock(ProductoRepository.class);
        Producto rec = prod(true, "ACTIVO", true);
        rec.setId(6L);
        when(repo.findById(5L)).thenReturn(Optional.of(publico()));
        when(repo.findByEstadoAndStockActualGreaterThan(eq(Constants.ESTADO_ACTIVO), eq(0), any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(rec)));
        assertThat(queries(repo).getRecomendaciones(5L, 4)).extracting(Producto::getId).containsExactly(6L);
    }

    private static ProductoCatalogQueries queries(ProductoRepository repo) {
        ProductoCatalogQueries q = new ProductoCatalogQueries(repo);
        ReflectionTestUtils.setField(q, "empresaPrincipalId", 1L);
        return q;
    }

    private static Producto conId(Producto p) { p.setId(5L); return p; }

    private static Producto publico() { return conId(prod(true, "ACTIVO", true)); }

    private static Producto invisible() { return conId(prod(false, "ACTIVO", true)); }

    private static Producto vendido() {
        Producto p = prod(true, "ACTIVO", true);
        p.setVendido(true);
        return conId(p);
    }

    private static Producto negocioNoVisible() { return conId(prod(true, "ACTIVO", false)); }

    @Test
    void destacadosYCarruselFiltranVisibleCatalogo() throws Exception {
        for (String m : new String[]{"findDestacadosPublicos", "findCarruselPublico"}) {
            String sql = ProductoRepository.class.getMethod(m, Integer.class).getAnnotation(Query.class).value();
            assertThat(sql).as(m).contains("visible_catalogo = TRUE").contains("estado_empresa = 'ACTIVO'");
        }
    }
}
