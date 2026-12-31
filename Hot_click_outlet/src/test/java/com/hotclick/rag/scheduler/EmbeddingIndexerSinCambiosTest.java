package com.hotclick.rag.scheduler;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.hotclick.rag.event.ProductoGuardadoEvent;
import com.hotclick.rag.repository.ProductoEmbeddingRepository;
import com.hotclick.rag.service.EmbeddingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("EmbeddingIndexerService — guardar un producto sin cambiar su texto")
class EmbeddingIndexerSinCambiosTest {

    private EmbeddingService voyage;
    private ProductoEmbeddingRepository repo;
    private EmbeddingIndexerService indexer;
    private ListAppender<ILoggingEvent> logs;
    private Logger logger;
    private Level nivelOriginal;

    @BeforeEach
    void setUp() {
        voyage = mock(EmbeddingService.class);
        repo = mock(ProductoEmbeddingRepository.class);
        when(repo.tablaDisponible()).thenReturn(true);
        indexer = new EmbeddingIndexerService(voyage, repo);

        logger = (Logger) LoggerFactory.getLogger(EmbeddingIndexerService.class);
        nivelOriginal = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(logs);
        logger.setLevel(nivelOriginal);
    }

    private ProductoGuardadoEvent evento(String nombre, String descripcion, String marca,
                                         String sku, String tags, String especificaciones) {
        return new ProductoGuardadoEvent(this, 7L, 3L, nombre, descripcion, marca, sku, tags, especificaciones);
    }

    @Test
    @DisplayName("Texto igual (solo cambió precio/stock) — no se llama al proveedor ni al upsert")
    void sinCambiosDeTexto_noLlamaAlProveedor() {
        ProductoGuardadoEvent ev = evento("Taza", "Taza de barro", "Sarchí", "SKU-1", "cafe", null);
        String texto = EmbeddingIndexerService.construirTextoIndexadoDesdeEvento(ev);
        when(repo.existeIndexadoAlDia(7L, 3L, texto)).thenReturn(true);

        indexer.onProductoGuardado(ev);

        verifyNoInteractions(voyage);
        verify(repo, never()).upsertEmbedding(any(), any(), any(), any());
        assertThat(logs.list).anyMatch(e -> e.getLevel() == Level.DEBUG
            && e.getFormattedMessage().contains("no se vuelve a indexar"));
    }

    @Test
    @DisplayName("Cambia cualquier campo de texto (nombre, descripción, marca, SKU, tags, specs) — sí se indexa")
    void cambiosDeTexto_seIndexan() {
        when(repo.existeIndexadoAlDia(any(), any(), anyString())).thenReturn(false);
        when(voyage.generarEmbedding(anyString())).thenReturn(new float[]{0.1f});

        List<ProductoGuardadoEvent> variantes = List.of(
            evento("Taza XL",        "Taza de barro",  "Sarchí",      "SKU-1", "cafe",           null),
            evento("Taza",           "Taza esmaltada", "Sarchí",      "SKU-1", "cafe",           null),
            evento("Taza",           "Taza de barro",  "Sarchí Azul", "SKU-1", "cafe",           null),
            evento("Taza",           "Taza de barro",  "Sarchí",      "SKU-2", "cafe",           null),
            evento("Taza",           "Taza de barro",  "Sarchí",      "SKU-1", "cafe artesanal", null),
            evento("Taza",           "Taza de barro",  "Sarchí",      "SKU-1", "cafe",           "Capacidad: 300 ml")
        );

        for (ProductoGuardadoEvent ev : variantes) {
            indexer.onProductoGuardado(ev);
        }

        verify(voyage, times(variantes.size())).generarEmbedding(anyString());
        verify(repo, times(variantes.size())).upsertEmbedding(eq(7L), eq(3L), any(), anyString());
    }

    @Test
    @DisplayName("La consulta de estado falla — se indexa igual y el error no se propaga")
    void consultaFallida_indexaIgual() {
        ProductoGuardadoEvent ev = evento("Taza", "Taza de barro", "Sarchí", "SKU-1", "cafe", null);
        when(repo.existeIndexadoAlDia(any(), any(), anyString())).thenThrow(new RuntimeException("BD caída"));
        when(voyage.generarEmbedding(anyString())).thenReturn(new float[]{0.1f});

        indexer.onProductoGuardado(ev);

        verify(voyage, times(1)).generarEmbedding(anyString());
        verify(repo, times(1)).upsertEmbedding(eq(7L), eq(3L), any(), anyString());
        assertThat(logs.list).noneMatch(e -> e.getLevel().isGreaterOrEqual(Level.ERROR));
    }
}
