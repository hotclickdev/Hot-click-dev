package com.hotclick.service.producto;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.transaction.annotation.Transactional;

/** Regresión prod 16-10: las anotaciones quedaron en esPublico y /recomendaciones daba 500 (LazyInitialization). */
class ProductoCatalogQueriesAnotacionesTest {

    @Test
    void getRecomendacionesEsTransaccionalYCacheable() throws Exception {
        Method m = ProductoCatalogQueries.class.getMethod("getRecomendaciones", Long.class, int.class);
        assertNotNull(m.getAnnotation(Transactional.class));
        assertNotNull(m.getAnnotation(Cacheable.class));
    }

    @Test
    void esPublicoNoLlevaAnotacionesDeProxy() throws Exception {
        Method m = ProductoCatalogQueries.class.getDeclaredMethod("esPublico", com.hotclick.model.Producto.class);
        assertNull(m.getAnnotation(Transactional.class));
        assertNull(m.getAnnotation(Cacheable.class));
    }

    /** Carga única al vencer: todos los @Cacheable compatibles (sin unless ni multi-caché) llevan sync = true. */
    @Test
    void metodosCompatiblesDelCatalogoLlevanSync() throws Exception {
        List<Method> metodos = List.of(
            ProductoCatalogQueries.class.getMethod("getRecomendaciones", Long.class, int.class),
            ProductoCatalogQueries.class.getMethod("listarPorMarca", Long.class, org.springframework.data.domain.Pageable.class),
            ProductoCatalogQueries.class.getMethod("listarTodosActivos", org.springframework.data.domain.Pageable.class),
            ProductoCatalogQueries.class.getMethod("listarPorCategoria", Long.class, org.springframework.data.domain.Pageable.class),
            ProductoCatalogQueries.class.getMethod("listarDestacados"),
            ProductoCatalogQueries.class.getMethod("listarCarrusel"),
            CategoriaCatalogoQueries.class.getMethod("categoriasConProductos"),
            CategoriaCatalogoQueries.class.getMethod("negociosDeCategoria", Long.class),
            com.hotclick.controller.CategoriaController.class.getMethod("listarPublicas"),
            com.hotclick.service.MarcaService.class.getMethod("listarPublicas"),
            com.hotclick.service.DashboardService.class.getMethod("obtenerMetricas", Long.class));
        for (Method m : metodos) {
            Cacheable c = m.getAnnotation(Cacheable.class);
            assertNotNull(c, m + " debe ser cacheable");
            assertTrue(c.sync(), m + " debe llevar sync = true");
            assertTrue(c.cacheNames().length + c.value().length <= 1, m + " con sync usa una sola caché");
            assertTrue(c.unless().isEmpty(), m + " con sync no admite unless");
        }
    }

    /** Spring falla si sync = true convive con unless: si un método pone unless, no puede llevar sync. */
    @Test
    void ningunCacheableCombinaSyncConUnless() {
        for (Class<?> tipo : List.of(ProductoCatalogQueries.class, CategoriaCatalogoQueries.class,
                                     com.hotclick.controller.CategoriaController.class,
                                     com.hotclick.service.MarcaService.class,
                                     com.hotclick.service.DashboardService.class)) {
            for (Method m : tipo.getDeclaredMethods()) {
                Cacheable c = m.getAnnotation(Cacheable.class);
                if (c != null && !c.unless().isEmpty()) {
                    assertFalse(c.sync(), m + " usa unless: debe quedarse sin sync");
                }
            }
        }
    }
}
