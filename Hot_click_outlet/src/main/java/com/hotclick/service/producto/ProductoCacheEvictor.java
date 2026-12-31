package com.hotclick.service.producto;

import com.hotclick.model.Producto;
import com.hotclick.utils.Constants;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Objects;

@Component
public class ProductoCacheEvictor {

    private final CacheManager cacheManager;

    public ProductoCacheEvictor(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    public void evictDashboard(Long empresaId) {
        trasCommit(() -> evictDashboardAhora(empresaId));
    }

    /** Vacía todo el catálogo: solo para cambios que afectan a muchos productos (p. ej. aprobar un negocio). */
    public void evictProductosPublicos() {
        trasCommit(this::evictProductosPublicosAhora);
    }

    /**
     * Cambio de UN producto: borra solo las entradas que lo muestran y las listas donde le toca aparecer.
     * El resto del catálogo (otras categorías, marcas y fichas) sigue en caché. Lo que quede corrido por
     * paginación vence solo con el TTL.
     */
    public void evictProducto(Producto producto) {
        if (producto == null || producto.getId() == null) {
            evictProductosPublicos();
            return;
        }
        CambioProducto cambio = CambioProducto.de(producto);
        trasCommit(() -> evictProductoAhora(cambio));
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

    private void evictProductoAhora(CambioProducto cambio) {
        Cache c = cacheManager.getCache("productos-publicos");
        if (c == null) return;
        if (c.getNativeCache() instanceof com.github.benmanes.caffeine.cache.Cache<?, ?> nativa) {
            nativa.asMap().entrySet().removeIf(e -> cambio.afecta(String.valueOf(e.getKey()), e.getValue()));
        } else {
            c.clear();
        }
    }

    /** Foto de lo que importa del producto, tomada antes del commit. Las claves son las de los {@code @Cacheable}. */
    private record CambioProducto(Long id, boolean publicable, boolean destacado, boolean carrusel,
                                  Long categoriaId, Long marcaId) {

        static CambioProducto de(Producto p) {
            boolean publicable = Boolean.TRUE.equals(p.getVisibleCatalogo())
                && !Boolean.TRUE.equals(p.getVendido())
                && !Objects.equals(p.getEstado(), Constants.ESTADO_INACTIVO);
            return new CambioProducto(p.getId(), publicable,
                Boolean.TRUE.equals(p.getDestacado()), Boolean.TRUE.equals(p.getEnCarrusel()),
                p.getCategoria() != null ? p.getCategoria().getId() : null,
                p.getMarca() != null ? p.getMarca().getId() : null);
        }

        boolean afecta(String clave, Object valor) {
            // Conteos y negocios por categoría: agregados, no listan productos.
            if (clave.startsWith("categoria") || clave.startsWith("rec-" + id + "-") || contiene(valor)) return true;
            return publicable && leTocaAparecer(clave);
        }

        private boolean leTocaAparecer(String clave) {
            return clave.startsWith("todos-")
                || (categoriaId != null && clave.startsWith("cat-" + categoriaId + "-"))
                || (marcaId != null && clave.startsWith("marca-" + marcaId + "-"))
                || (destacado && clave.equals("destacados"))
                || (carrusel && clave.equals("carrusel"));
        }

        private boolean contiene(Object valor) {
            Iterable<?> elementos = null;
            if (valor instanceof Slice<?> pagina) elementos = pagina.getContent();
            else if (valor instanceof Iterable<?> lista) elementos = lista;
            if (elementos == null) return false;
            for (Object o : elementos) {
                if (o instanceof Producto p && Objects.equals(p.getId(), id)) return true;
            }
            return false;
        }
    }
}
