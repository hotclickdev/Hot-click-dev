package com.hotclick.sse;

import com.hotclick.controller.StockNotificationController;
import com.hotclick.model.Producto;
import com.hotclick.repository.ProductoRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("StockSseRegistry — vencimiento, topes y conteo de conexiones")
class StockSseRegistryTest {

    private final StockSseRegistry registry = new StockSseRegistry();

    @Test
    @DisplayName("doble limpieza: el contador vuelve a 0 y la clave sale del mapa")
    void dobleLimpiezaDescuentaUnaSolaVez() {
        SseEmitter emitter = registry.register(1L, 100L);

        assertThat(activas()).isEqualTo(1);

        Runnable cleanup = (Runnable) ReflectionTestUtils.getField(emitter, "completionCallback");
        cleanup.run();
        cleanup.run();

        assertThat(activas()).isZero();
        assertThat(mapa()).isEmpty();
    }

    @Test
    @DisplayName("tope total: la conexión 501 se rechaza sin superar el máximo")
    void topeTotalNoSeSupera() {
        for (int i = 0; i < StockSseRegistry.MAX_TOTAL_CONNECTIONS; i++) {
            registry.register((long) i, 1L);
        }

        assertThat(activas()).isEqualTo(StockSseRegistry.MAX_TOTAL_CONNECTIONS);
        assertThatThrownBy(() -> registry.register(9999L, 1L))
            .isInstanceOf(StockSseRegistry.LimiteConexionesException.class);
        assertThat(activas()).isEqualTo(StockSseRegistry.MAX_TOTAL_CONNECTIONS);
    }

    @Test
    @DisplayName("tope por producto: la conexión 51 del mismo producto se rechaza")
    void topePorProductoNoSeSupera() {
        for (int i = 0; i < StockSseRegistry.MAX_CONNECTIONS_PER_PRODUCT; i++) {
            registry.register(1L, 100L);
        }

        assertThatThrownBy(() -> registry.register(1L, 100L))
            .isInstanceOf(StockSseRegistry.LimiteConexionesException.class);
        assertThat(activas()).isEqualTo(StockSseRegistry.MAX_CONNECTIONS_PER_PRODUCT);

        registry.register(1L, 200L);
        assertThat(activas()).isEqualTo(StockSseRegistry.MAX_CONNECTIONS_PER_PRODUCT + 1);
    }

    @Test
    @DisplayName("lugar liberado al cerrar: se puede volver a entrar tras liberar un cupo")
    void lugarLiberadoAlCerrar() {
        SseEmitter primero = null;
        for (int i = 0; i < StockSseRegistry.MAX_CONNECTIONS_PER_PRODUCT; i++) {
            SseEmitter e = registry.register(1L, 100L);
            if (primero == null) primero = e;
        }

        ((Runnable) ReflectionTestUtils.getField(primero, "completionCallback")).run();
        assertThat(activas()).isEqualTo(StockSseRegistry.MAX_CONNECTIONS_PER_PRODUCT - 1);

        registry.register(1L, 100L);
        assertThat(activas()).isEqualTo(StockSseRegistry.MAX_CONNECTIONS_PER_PRODUCT);
    }

    @Test
    @DisplayName("controlador: producto no visible responde 404 y no registra conexión")
    void controladorProductoNoVisibleDevuelve404() throws Exception {
        ProductoRepository repo = mock(ProductoRepository.class);
        StockSseRegistry registryMock = mock(StockSseRegistry.class);
        StockNotificationController controller = new StockNotificationController(repo, registryMock);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();

        Producto p = new Producto();
        p.setId(99L);
        when(repo.findById(99L)).thenReturn(Optional.of(p));
        when(repo.esPublicable(99L)).thenReturn(false);

        mvc.perform(get("/api/marketplace/productos/99/stock-stream")
                .accept(MediaType.TEXT_EVENT_STREAM))
            .andExpect(status().isNotFound())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
        verify(registryMock, never()).register(any(), any());
    }

    @Test
    @DisplayName("controlador: tope alcanzado responde 503 con Retry-After")
    void controladorTopeResponde503ConRetryAfter() throws Exception {
        ProductoRepository repo = mock(ProductoRepository.class);
        StockSseRegistry registryMock = mock(StockSseRegistry.class);
        StockNotificationController controller = new StockNotificationController(repo, registryMock);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();

        Producto p = mock(Producto.class);
        when(p.getEmpresaId()).thenReturn(1L);
        when(repo.findById(5L)).thenReturn(Optional.of(p));
        when(repo.esPublicable(5L)).thenReturn(true);
        when(registryMock.register(1L, 5L))
            .thenThrow(new StockSseRegistry.LimiteConexionesException("tope"));

        mvc.perform(get("/api/marketplace/productos/5/stock-stream")
                .accept(MediaType.TEXT_EVENT_STREAM))
            .andExpect(status().isServiceUnavailable())
            .andExpect(header().string("Retry-After", "60"))
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @Test
    @DisplayName("altas simultáneas al mismo producto: entran exactamente las del tope")
    void altasSimultaneasMismoProducto() throws Exception {
        int aceptadas = registrarALaVez(20, 5, (hilo, n) -> registry.register(1L, 100L));

        assertThat(aceptadas).isEqualTo(StockSseRegistry.MAX_CONNECTIONS_PER_PRODUCT);
        assertThat(activas()).isEqualTo(StockSseRegistry.MAX_CONNECTIONS_PER_PRODUCT);
        assertThat(registry.suscriptores(1L, 100L)).hasSize(StockSseRegistry.MAX_CONNECTIONS_PER_PRODUCT);
    }

    @Test
    @DisplayName("altas simultáneas a productos distintos: el tope total no se supera")
    void altasSimultaneasTopeTotal() throws Exception {
        int aceptadas = registrarALaVez(20, 40, (hilo, n) -> registry.register((long) hilo, (long) n));

        assertThat(aceptadas).isEqualTo(StockSseRegistry.MAX_TOTAL_CONNECTIONS);
        assertThat(activas()).isEqualTo(StockSseRegistry.MAX_TOTAL_CONNECTIONS);
    }

    /** Cada hilo intenta {@code porHilo} altas tras una salida común; devuelve cuántas se aceptaron. */
    private int registrarALaVez(int hilos, int porHilo, BiConsumer<Integer, Integer> alta) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        CountDownLatch salida = new CountDownLatch(1);
        AtomicInteger aceptadas = new AtomicInteger();
        try {
            List<Future<Void>> pendientes = new ArrayList<>();
            for (int i = 0; i < hilos; i++) {
                int hilo = i;
                pendientes.add(pool.submit(() -> {
                    assertThat(salida.await(10, TimeUnit.SECONDS)).as("arranque común").isTrue();
                    for (int n = 0; n < porHilo; n++) {
                        try {
                            alta.accept(hilo, n);
                            aceptadas.incrementAndGet();
                        } catch (StockSseRegistry.LimiteConexionesException lleno) {
                            // Rechazo esperado al llegar al tope.
                        }
                    }
                    return null;
                }));
            }
            salida.countDown();
            for (Future<Void> f : pendientes) f.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        return aceptadas.get();
    }

    private int activas() {
        return ((AtomicInteger) ReflectionTestUtils.getField(registry, "activeConnections")).get();
    }

    private Map<?, ?> mapa() {
        return (Map<?, ?>) ReflectionTestUtils.getField(registry, "registry");
    }
}
