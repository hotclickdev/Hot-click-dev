package com.hotclick.service.producto;

import com.hotclick.controller.producto.ProductoWriteHandler;
import com.hotclick.model.Producto;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.ProductoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Escrituras masivas de productos: limpian la caché del catálogo")
class ProductoEscriturasLimpianCacheTest {

    @Mock ProductoRepository productoRepository;
    @Mock ProductoAccessGuard productoAccessGuard;
    @Mock ProductoCacheEvictor cacheEvictor;
    @Mock ProductoService productoService;
    @Mock CompanyScope companyScope;
    @InjectMocks ProductoBulkOperationsService bulk;
    @InjectMocks ProductoWriteHandler handler;

    @Test
    void archivarSinStock_limpia() {
        when(productoAccessGuard.requireEmpresaIdOrAdmin()).thenReturn(7L);
        when(productoRepository.findActivosSinStockByEmpresaId(7L)).thenReturn(List.of(new Producto()));

        bulk.archivarSinStock();

        verify(cacheEvictor).evictProductosPublicos();
    }

    @Test
    void archivarSinStock_sinCambios_noLimpia() {
        when(productoAccessGuard.requireEmpresaIdOrAdmin()).thenReturn(7L);
        when(productoRepository.findActivosSinStockByEmpresaId(7L)).thenReturn(List.of());

        bulk.archivarSinStock();

        verify(cacheEvictor, never()).evictProductosPublicos();
    }

    @Test
    void ajustarPrecios_limpia() {
        Producto p = new Producto();
        p.setPrecioVenta(1000);
        when(productoAccessGuard.requireEmpresaIdOrAdmin()).thenReturn(7L);
        when(productoRepository.findActivosByEmpresaId(7L)).thenReturn(List.of(p));

        bulk.ajustarPrecios(10);

        verify(cacheEvictor).evictProductosPublicos();
    }

    @Test
    void ofertaPorCategoria_limpia() {
        when(companyScope.requireEmpresaIdOrAdmin()).thenReturn(7L);
        when(productoRepository.findByCategoriaIdAndEmpresaId(5L, 7L)).thenReturn(List.of(new Producto()));

        handler.aplicarOfertaCategoria(5L, Map.of("enOferta", false));

        verify(productoService).evictProductosPublicos();
    }
}
