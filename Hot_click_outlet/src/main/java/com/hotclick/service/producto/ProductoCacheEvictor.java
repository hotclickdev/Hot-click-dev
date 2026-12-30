package com.hotclick.service.producto;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class ProductoCacheEvictor {

    private final CacheManager cacheManager;

    public ProductoCacheEvictor(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    public void evictDashboard(Long empresaId) {
        trasCommit(() -> evictDashboardAhora(empresaId));
    }

    public void evictProductosPublicos() {
        trasCommit(this::evictProductosPublicosAhora);
    }

    /**
     * Vacía la caché DESPUÉS del commit si hay transacción activa: vaciarla antes permite que una visita
     * concurrente vuelva a guardar el dato viejo hasta que la transacción confirma. Sin transacción, de inmediato.
     */
    private void trasCommit(Runnable limpieza) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { limpieza.run(); }
            });
        } else {
            limpieza.run();
        }
    }

    @SuppressWarnings("null")
    private void evictDashboardAhora(Long empresaId) {
        Cache c = cacheManager.getCache("dashboard-metricas");
        if (c == null) return;
        if (empresaId != null) {
            c.evict(empresaId.toString());
        } else {
            c.evict("global");
        }
    }

    @SuppressWarnings("null")
    private void evictProductosPublicosAhora() {
        Cache c = cacheManager.getCache("productos-publicos");
        if (c != null) c.clear();
    }
}
