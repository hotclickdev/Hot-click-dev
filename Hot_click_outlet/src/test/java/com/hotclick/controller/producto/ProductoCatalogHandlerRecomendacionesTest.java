package com.hotclick.controller.producto;

import com.hotclick.service.ProductoService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ProductoCatalogHandlerRecomendacionesTest {

    @Mock ProductoService productoService;
    @InjectMocks ProductoCatalogHandler handler;

    @Test
    void elLimiteSeAcotaAlMaximoPublico() {
        handler.recomendaciones(1L, Integer.MAX_VALUE);
        handler.recomendaciones(1L, -1);

        verify(productoService).getRecomendaciones(1L, 50);
        verify(productoService).getRecomendaciones(1L, 12);
    }
}
