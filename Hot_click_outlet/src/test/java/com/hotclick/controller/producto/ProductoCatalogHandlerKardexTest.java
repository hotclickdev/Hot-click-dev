package com.hotclick.controller.producto;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.service.StockService;
import com.hotclick.service.producto.ProductoAccessGuard;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import org.springframework.data.domain.Page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * QA g0418362 | /kardex: «no existe» y «de otra empresa» dan el mismo 404; el dueño sigue viendo 200.
 */
@DisplayName("[g0418362] /kardex 404 uniforme")
class ProductoCatalogHandlerKardexTest {

    static ProductoCatalogHandler handler(ProductoAccessGuard guard, StockService stock) {
        ProductoCatalogHandler h = new ProductoCatalogHandler();
        ReflectionTestUtils.setField(h, "productoAccessGuard", guard);
        ReflectionTestUtils.setField(h, "stockService", stock);
        // Sin ajustes de visibilidad: el mock responde «no oculta».
        ReflectionTestUtils.setField(h, "productoRepository",
            mock(com.hotclick.repository.ProductoRepository.class));
        ReflectionTestUtils.setField(h, "visibilidadEmpleado",
            mock(com.hotclick.security.VisibilidadEmpleado.class));
        return h;
    }

    @Test
    @DisplayName("Existencias ocultas al equipo: 403 sin consultar movimientos")
    void existenciasOcultas403() {
        StockService stock = mock(StockService.class);
        ProductoCatalogHandler h = handler(mock(ProductoAccessGuard.class), stock);
        var visibilidad = mock(com.hotclick.security.VisibilidadEmpleado.class);
        when(visibilidad.oculta((Long) null, com.hotclick.security.VisibilidadEmpleado.Dato.EXISTENCIAS))
            .thenReturn(true);
        ReflectionTestUtils.setField(h, "visibilidadEmpleado", visibilidad);
        assertThat(h.kardex(5L, 0, 50).getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(stock);
    }

    @Test
    @DisplayName("BAJO | dueño del producto: 200 con movimientos")
    void dueno200() {
        ProductoAccessGuard guard = mock(ProductoAccessGuard.class);
        StockService stock = mock(StockService.class);
        when(stock.historialPorProducto(1L, 0, 50)).thenReturn(Page.empty());
        var res = handler(guard, stock).kardex(1L, 0, 50);
        assertThat(res.getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("BAJO | producto de otro negocio: 404 «Producto no encontrado»")
    void otroNegocio404() {
        ProductoAccessGuard guard = mock(ProductoAccessGuard.class);
        doThrow(new TenantAccessDeniedException("Es de otra empresa")).when(guard).assertCanAccessProducto(2L);
        var res = handler(guard, Mockito.mock(StockService.class)).kardex(2L, 0, 50);
        assertThat(res.getStatusCode().value()).isEqualTo(404);
        assertThat(res.getBody().getMessage()).isEqualTo("Producto no encontrado");
    }

    @Test
    @DisplayName("BAJO | id inexistente: 404 idéntico al de otro negocio")
    void inexistente404() {
        ProductoAccessGuard guard = mock(ProductoAccessGuard.class);
        doThrow(new RecursoNoEncontradoException("Producto no encontrado")).when(guard).assertCanAccessProducto(3L);
        var res = handler(guard, Mockito.mock(StockService.class)).kardex(3L, 0, 50);
        assertThat(res.getStatusCode().value()).isEqualTo(404);
        assertThat(res.getBody().getMessage()).isEqualTo("Producto no encontrado");
    }

    @Test
    @DisplayName("BAJO | otra excepción: error genérico sin mensaje interno")
    void otroErrorGenerico() {
        ProductoAccessGuard guard = mock(ProductoAccessGuard.class);
        doThrow(new IllegalStateException("fallo de BD")).when(guard).assertCanAccessProducto(4L);
        var res = handler(guard, Mockito.mock(StockService.class)).kardex(4L, 0, 50);
        assertThat(res.getStatusCode().value()).isEqualTo(500);
        assertThat(res.getBody().getMessage()).doesNotContain("fallo de BD");
    }
}
