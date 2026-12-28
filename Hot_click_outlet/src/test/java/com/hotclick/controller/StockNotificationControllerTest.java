package com.hotclick.controller;

import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.sse.StockSseRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter.DataWithMediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pruebas unitarias de stockStream(): sin MockMvc, mockea ProductoRepository y
 * usa una instancia real de StockSseRegistry; el mapa interno se inspecciona
 * vía ReflectionTestUtils porque register() solo entrega instancias reales.
 */
@DisplayName("StockNotificationController — stream SSE público de stock por producto")
class StockNotificationControllerTest {

    private static final Long PRODUCTO_ID  = 1L;
    private static final Long EMPRESA_ID   = 7L;
    private static final Integer STOCK     = 12;

    private ProductoRepository productoRepository;
    private StockSseRegistry registry;
    private StockNotificationController controller;

    @BeforeEach
    void setUp() {
        productoRepository = mock(ProductoRepository.class);
        registry = new StockSseRegistry();
        controller = new StockNotificationController(productoRepository, registry);
    }

    @Test
    @DisplayName("Producto inexistente → 404 y ninguna conexión registrada")
    void productoInexistenteDevuelve404() {
        when(productoRepository.findById(99L)).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> controller.stockStream(99L));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
        assertTrue(mapaInterno().isEmpty());
    }

    @Test
    @DisplayName("Producto sin empresa asociada → 500 y ninguna conexión registrada")
    void productoSinEmpresaDevuelve500() {
        when(productoRepository.findById(5L)).thenReturn(Optional.of(producto(5L, null, 3)));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
            () -> controller.stockStream(5L));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, ex.getStatusCode());
        assertTrue(mapaInterno().isEmpty());
    }

    @Test
    @DisplayName("Producto normal → devuelve emitter y lo registra en 'empresaId:productoId' correctos")
    void registraEmitterParaEmpresaYProductoCorrectos() {
        when(productoRepository.findById(PRODUCTO_ID))
            .thenReturn(Optional.of(producto(PRODUCTO_ID, EMPRESA_ID, STOCK)));

        SseEmitter emitter = controller.stockStream(PRODUCTO_ID);

        assertNotNull(emitter);
        CopyOnWriteArraySet<SseEmitter> suscriptores =
            mapaInterno().get(EMPRESA_ID + ":" + PRODUCTO_ID);
        assertNotNull(suscriptores);
        assertSame(emitter, suscriptores.iterator().next());
    }

    @Test
    @DisplayName("Producto normal → el snapshot inicial contiene id_producto y stock_actual")
    void snapshotInicialContieneIdProductoYStockActual() throws Exception {
        StockSseRegistry registryMock = mock(StockSseRegistry.class);
        SseEmitter emitterMock = mock(SseEmitter.class);
        when(registryMock.register(EMPRESA_ID, PRODUCTO_ID)).thenReturn(emitterMock);
        controller = new StockNotificationController(productoRepository, registryMock);
        when(productoRepository.findById(PRODUCTO_ID))
            .thenReturn(Optional.of(producto(PRODUCTO_ID, EMPRESA_ID, STOCK)));

        SseEmitter resultado = controller.stockStream(PRODUCTO_ID);

        assertSame(emitterMock, resultado);
        verify(registryMock).register(EMPRESA_ID, PRODUCTO_ID);
        ArgumentCaptor<SseEmitter.SseEventBuilder> captor =
            ArgumentCaptor.forClass(SseEmitter.SseEventBuilder.class);
        verify(emitterMock).send(captor.capture());
        String snapshot = captor.getValue().build().stream()
            .map(DataWithMediaType::getData)
            .filter(String.class::isInstance)
            .map(String.class::cast)
            .collect(Collectors.joining());
        assertTrue(snapshot.contains("\"id_producto\":" + PRODUCTO_ID));
        assertTrue(snapshot.contains("\"stock_actual\":" + STOCK));
    }

    @SuppressWarnings("unchecked")
    private Map<String, CopyOnWriteArraySet<SseEmitter>> mapaInterno() {
        return (Map<String, CopyOnWriteArraySet<SseEmitter>>) ReflectionTestUtils.getField(registry, "registry");
    }

    private Producto producto(Long id, Long empresaId, Integer stockActual) {
        Producto p = new Producto();
        p.setId(id);
        p.setStockActual(stockActual);
        if (empresaId != null) {
            Empresa empresa = new Empresa();
            empresa.setId(empresaId);
            p.setEmpresa(empresa);
        }
        return p;
    }
}
