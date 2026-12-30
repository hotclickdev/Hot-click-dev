package com.hotclick.service.producto;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;

/**
 * N-032: evita que un doble envío del alta cree dos productos iguales. La clave se reserva ANTES de crear y de
 * forma atómica: comprobar primero y guardar después dejaba pasar dos envíos simultáneos. Vive en memoria
 * (5 minutos, ver {@code CacheConfig}), así que cubre una sola instancia de la aplicación.
 */
@Service
public class ProductoIdempotencyService {

    private static final String CACHE_NAME = "idempotency-keys";

    private final CacheManager cacheManager;

    public ProductoIdempotencyService(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    /** @return false si ese negocio ya usó la clave (alta en curso o terminada). Sin clave siempre es true. */
    public boolean reservar(Long empresaId, String idempotencyKey) {
        Cache cache = cacheSiAplica(idempotencyKey);
        return cache == null || cache.putIfAbsent(clave(empresaId, idempotencyKey), Boolean.TRUE) == null;
    }

    /** El alta no se completó: la misma clave puede reintentarse. */
    public void liberar(Long empresaId, String idempotencyKey) {
        Cache cache = cacheSiAplica(idempotencyKey);
        if (cache != null) cache.evict(clave(empresaId, idempotencyKey));
    }

    private Cache cacheSiAplica(String idempotencyKey) {
        return idempotencyKey == null || idempotencyKey.isBlank() ? null : cacheManager.getCache(CACHE_NAME);
    }

    /** Por negocio: la clave de uno nunca bloquea el alta de otro. */
    private static String clave(Long empresaId, String idempotencyKey) {
        return empresaId + ":" + idempotencyKey.trim();
    }
}
