package com.hotclick.service.producto;

import com.hotclick.model.Categoria;
import com.hotclick.model.Producto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.data.domain.PageImpl;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ProductoCacheEvictor — un producto no vacía el catálogo entero")
class ProductoCacheEvictorSelectivoTest {

    private Cache cache;
    private ProductoCacheEvictor evictor;

    @BeforeEach
    void setUp() {
        CaffeineCacheManager manager = new CaffeineCacheManager("productos-publicos");
        cache = manager.getCache("productos-publicos");
        evictor = new ProductoCacheEvictor(manager);
        Producto ajeno = producto(99L, 8L);
        cache.put("todos-0-12", new PageImpl<>(List.of(ajeno)));
        cache.put("cat-5-0-12", new PageImpl<>(List.of(ajeno)));
        cache.put("cat-8-0-12", new PageImpl<>(List.of(ajeno)));
        cache.put("marca-3-0-12", new PageImpl<>(List.of(ajeno)));
        cache.put("rec-99-4", List.of(ajeno));
        cache.put("rec-1-4", List.of(ajeno));
        cache.put("destacados", List.of(ajeno));
        cache.put("categorias-con-productos", List.of());
    }

    @Test
    @DisplayName("producto visible: caen sus listas y se conservan las de otros")
    void visibleConservaLoAjeno() {
        evictor.evictProducto(producto(1L, 5L));

        assertThat(cache.get("todos-0-12")).isNull();
        assertThat(cache.get("cat-5-0-12")).isNull();
        assertThat(cache.get("rec-1-4")).isNull();
        assertThat(cache.get("categorias-con-productos")).isNull();
        assertThat(cache.get("cat-8-0-12")).isNotNull();
        assertThat(cache.get("marca-3-0-12")).isNotNull();
        assertThat(cache.get("rec-99-4")).isNotNull();
        assertThat(cache.get("destacados")).isNotNull();
    }

    @Test
    @DisplayName("producto oculto: cae toda entrada que todavía lo muestre")
    void ocultoCaeDondeAparecia() {
        Producto oculto = producto(1L, 5L);
        oculto.setVisibleCatalogo(false);
        cache.put("destacados", List.of(producto(1L, 5L)));
        cache.put("marca-3-0-12", new PageImpl<>(List.of(producto(1L, 5L))));

        evictor.evictProducto(oculto);

        assertThat(cache.get("destacados")).isNull();
        assertThat(cache.get("marca-3-0-12")).isNull();
        assertThat(cache.get("todos-0-12")).isNotNull();
        assertThat(cache.get("cat-5-0-12")).isNotNull();
    }

    @Test
    @DisplayName("sin id o con un caché que no es Caffeine: se vacía todo")
    void anteLaDudaVaciaTodo() {
        evictor.evictProducto(new Producto());
        assertThat(cache.get("cat-8-0-12")).isNull();

        ConcurrentMapCacheManager otro = new ConcurrentMapCacheManager("productos-publicos");
        otro.getCache("productos-publicos").put("cat-8-0-12", "x");
        new ProductoCacheEvictor(otro).evictProducto(producto(1L, 5L));
        assertThat(otro.getCache("productos-publicos").get("cat-8-0-12")).isNull();
    }

    private static Producto producto(Long id, Long categoriaId) {
        Categoria categoria = new Categoria();
        categoria.setId(categoriaId);
        Producto p = new Producto();
        p.setId(id);
        p.setCategoria(categoria);
        return p;
    }
}
