package com.hotclick.service.producto;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("ProductoCacheEvictor — vacía la caché al confirmar la transacción")
class ProductoCacheEvictorTest {

    private CacheManager cacheManager;
    private Cache cacheProductos;
    private Cache cacheDashboard;
    private ProductoCacheEvictor evictor;

    @BeforeEach
    void setUp() {
        cacheManager = mock(CacheManager.class);
        cacheProductos = mock(Cache.class);
        cacheDashboard = mock(Cache.class);
        when(cacheManager.getCache("productos-publicos")).thenReturn(cacheProductos);
        when(cacheManager.getCache("dashboard-metricas")).thenReturn(cacheDashboard);
        evictor = new ProductoCacheEvictor(cacheManager);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("evictProductosPublicos sin transacción: vacía de inmediato")
    void productosSinTransaccionVaciaAlMomento() {
        evictor.evictProductosPublicos();

        verify(cacheProductos).clear();
    }

    @Test
    @DisplayName("evictProductosPublicos dentro de una transacción: sigue llena hasta el commit y vacía después")
    void productosEnTransaccionEsperaAlCommit() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            evictor.evictProductosPublicos();

            verify(cacheProductos, never()).clear();

            for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) {
                s.afterCommit();
            }
            verify(cacheProductos).clear();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("evictProductosPublicos con rollback: no vacía")
    void productosConRollbackNoVacia() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            evictor.evictProductosPublicos();

            for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) {
                s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            }
            verify(cacheProductos, never()).clear();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("evictDashboard sin transacción: vacía la clave de la empresa de inmediato")
    void dashboardSinTransaccionVaciaAlMomento() {
        evictor.evictDashboard(42L);

        verify(cacheDashboard).evict("42");
    }

    @Test
    @DisplayName("evictDashboard dentro de una transacción: sigue llena hasta el commit y vacía después")
    void dashboardEnTransaccionEsperaAlCommit() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            evictor.evictDashboard(42L);

            verify(cacheDashboard, never()).evict("42");

            for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) {
                s.afterCommit();
            }
            verify(cacheDashboard).evict("42");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("evictDashboard con rollback: no vacía")
    void dashboardConRollbackNoVacia() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            evictor.evictDashboard(42L);

            for (TransactionSynchronization s : TransactionSynchronizationManager.getSynchronizations()) {
                s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            }
            verify(cacheDashboard, never()).evict("42");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
