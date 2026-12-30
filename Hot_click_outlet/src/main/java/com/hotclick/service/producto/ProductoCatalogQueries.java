package com.hotclick.service.producto;

import com.hotclick.model.Producto;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.utils.Constants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class ProductoCatalogQueries {

    /** La tienda principal no lleva badge de emprendimiento en el catálogo público. */
    @Value("${EMPRESA_PRINCIPAL_ID:1}")
    private Long empresaPrincipalId;

    private final ProductoRepository productoRepository;

    public ProductoCatalogQueries(ProductoRepository productoRepository) {
        this.productoRepository = productoRepository;
    }

    /** VIS-3c: mismo filtro que el catálogo público: visible en catálogo, sin vender y negocio ACTIVO + visible. */
    static boolean esPublico(Producto p) {
        if (p == null || !Boolean.TRUE.equals(p.getVisibleCatalogo()) || Boolean.TRUE.equals(p.getVendido())) return false;
        var e = p.getEmpresa() != null ? p.getEmpresa() : (p.getBodega() != null ? p.getBodega().getEmpresa() : null);
        return e != null && "ACTIVO".equals(String.valueOf(e.getEstadoEmpresa()))
            && !Boolean.FALSE.equals(e.getVisibilidadPublica())
            && !e.isEsPrueba()
            && com.hotclick.catalogo.CatalogoPublicoGate.membresiaConfirmada(e.getEstadoPlan());
    }

    @Cacheable(value = "productos-publicos", key = "'rec-' + #id + '-' + #limit", sync = true)
    @Transactional(readOnly = true)
    public List<Producto> getRecomendaciones(Long id, int limit) {
        Producto base = productoRepository.findById(id).orElse(null);
        // Ficha no pública (oculta, vendida o negocio no visible): misma respuesta que si no existiera.
        if (base == null || !esPublico(base)) return List.of();

        List<Producto> result = new ArrayList<>();

        // Primero intentar misma categoría
        if (base.getCategoria() != null) {
            List<Producto> sameCategory = productoRepository
                .findByCategoriaIdAndEstadoAndStockActualGreaterThan(
                    base.getCategoria().getId(), Constants.ESTADO_ACTIVO, 0, PageRequest.of(0, limit + 1))
                .getContent().stream()
                .filter(p -> !p.getId().equals(id))
                .filter(ProductoCatalogQueries::esPublico)
                .limit(limit)
                .toList();
            result.addAll(sameCategory);
        }

        // Rellenar con productos de cualquier categoría si faltan
        if (result.size() < limit) {
            int needed = limit - result.size() + 1;
            Set<Long> exclude = new HashSet<>();
            exclude.add(id);
            result.forEach(p -> exclude.add(p.getId()));
            List<Producto> general = productoRepository
                .findByEstadoAndStockActualGreaterThan(Constants.ESTADO_ACTIVO, 0, PageRequest.of(0, needed * 3))
                .getContent().stream()
                .filter(p -> !exclude.contains(p.getId()))
                .filter(ProductoCatalogQueries::esPublico)
                .limit(needed)
                .toList();
            result.addAll(general);
        }

        return result.stream().limit(limit).toList();
    }

    @Cacheable(value = "productos-publicos", key = "'marca-' + #marcaId + '-' + #pageable.pageNumber + '-' + #pageable.pageSize", sync = true)
    @Transactional(readOnly = true)
    public Page<Producto> listarPorMarca(Long marcaId, Pageable pageable) {
        // Solo negocios aprobados y visibles
        var page = productoRepository.findByMarcaPublico(marcaId, Constants.ESTADO_ACTIVO, pageable);
        page.forEach(this::poblarBadgeEmpresa);
        return page;
    }

    @Transactional(readOnly = true)
    public Page<Producto> listarProductosDisponibles(Pageable pageable) {
        return productoRepository.findByEstado(Constants.ESTADO_ACTIVO, pageable);
    }

    @Cacheable(value = "productos-publicos", key = "'todos-' + #pageable.pageNumber + '-' + #pageable.pageSize", sync = true)
    @Transactional(readOnly = true)
    public Page<Producto> listarTodosActivos(Pageable pageable) {
        // Solo negocios aprobados visibles en catálogo público
        var page = productoRepository.findByEstadoAndEmpresaAprobada(Constants.ESTADO_ACTIVO, pageable);
        page.forEach(this::poblarBadgeEmpresa);
        return page;
    }

    @Cacheable(value = "productos-publicos", key = "'cat-' + #categoriaId + '-' + #pageable.pageNumber + '-' + #pageable.pageSize", sync = true)
    @Transactional(readOnly = true)
    public Page<Producto> listarPorCategoria(Long categoriaId, Pageable pageable) {
        var page = productoRepository.findByCategoriaPublico(categoriaId, Constants.ESTADO_ACTIVO, pageable);
        page.forEach(this::poblarBadgeEmpresa);
        return page;
    }

    @Cacheable(value = "productos-publicos", key = "'destacados'", sync = true)
    @Transactional(readOnly = true)
    public List<Producto> listarDestacados() {
        // QA 2026-11-30 (B1): sin el nombre de la tienda, el front mostraba "HotClick" como vendedor.
        return conBadge(productoRepository.findDestacadosPublicos(Constants.ESTADO_ACTIVO));
    }

    @Cacheable(value = "productos-publicos", key = "'carrusel'", sync = true)
    @Transactional(readOnly = true)
    public List<Producto> listarCarrusel() {
        return conBadge(productoRepository.findCarruselPublico(Constants.ESTADO_ACTIVO));
    }

    /**
     * Productos en oferta: de un negocio (vendedor con sesión) o del catálogo público. Con el nombre de la tienda,
     * leído dentro de la transacción (open-in-view=false).
     */
    @Transactional(readOnly = true)
    public List<Producto> listarEnOferta(Long empresaId) {
        // tenant-global-ok: ofertas públicas: la rama nula solo trae productos visibles en catálogo de negocios aprobados
        return conBadge(empresaId != null
            ? productoRepository.findByEnOfertaTrueAndEmpresaIdAndVisibleCatalogoTrue(empresaId)
            : productoRepository.findByEnOfertaTrueAndVisibleCatalogoTrue());
    }

    private List<Producto> conBadge(List<Producto> productos) {
        productos.forEach(this::poblarBadgeEmpresa);
        return productos;
    }

    @Transactional(readOnly = true)
    public List<Producto> listarArticulosUnicos() {
        return productoRepository.findByEsUnicoTrueAndVendidoFalseAndEstado(Constants.ESTADO_ACTIVO);
    }

    @Transactional(readOnly = true)
    public List<Producto> productosConStockBajo() {
        return productoRepository.findProductosConStockBajo();
    }

    /**
     * Copia nombre y slug de la empresa a campos transient del producto,
     * dentro de la transacción (open-in-view=false impide hacerlo al serializar).
     * Los productos de la tienda principal (empresa null) no llevan badge.
     */
    /**
     * Tienda visible de cada producto, con la misma regla que el badge del catálogo público.
     * Los productos de la tienda principal o de negocios no visibles no aparecen en el mapa.
     */
    @Transactional(readOnly = true)
    public Map<Long, String> tiendasVisibles(Collection<Long> ids) {
        Map<Long, String> tiendas = new HashMap<>();
        if (ids == null || ids.isEmpty()) return tiendas;
        for (Producto p : productoRepository.findAllById(ids)) {
            poblarBadgeEmpresa(p);
            if (p.getEmpresaNombre() != null) tiendas.put(p.getId(), p.getEmpresaNombre());
        }
        return tiendas;
    }

    /**
     * Ficha pública: nombre de la tienda (y enlace si es pública) en el producto que se devuelve, leyendo el negocio
     * dentro de una transacción (el producto de la ficha puede venir sin la relación cargada). Best-effort.
     */
    @Transactional(readOnly = true)
    public void poblarVendedorFicha(Producto destino) {
        if (destino == null || destino.getId() == null) return;
        productoRepository.findById(destino.getId()).ifPresent(cargado -> {
            var e = cargado.getEmpresa();
            if (e == null || e.getId().equals(empresaPrincipalId)) return;
            // La ficha ya pasó el guard de acceso: el vendedor es siempre el nombre de la tienda (nunca la bodega);
            // el enlace a la tienda, solo si es pública y tiene slug.
            destino.setEmpresaNombre(com.hotclick.utils.EmpresaNombre.mostrar(e, null));
            destino.setEmpresaSlug(Boolean.TRUE.equals(e.getVisibilidadPublica()) ? e.getSlug() : null);
        });
    }

    public void poblarBadgeEmpresa(Producto p) {
        var e = p.getEmpresa();
        if (e == null || !Boolean.TRUE.equals(e.getVisibilidadPublica()) || e.getSlug() == null) return;
        if (e.getId().equals(empresaPrincipalId)) return;
        p.setEmpresaNombre(com.hotclick.utils.EmpresaNombre.mostrar(e, null));
        p.setEmpresaSlug(e.getSlug());
    }

    /**
     * Página del catálogo público con filtros y orden. Sin caché a propósito: tienda y precio son texto libre del
     * visitante y llenarían el caché compartido (500 entradas), desalojando las páginas que sí se repiten.
     */
    @Transactional(readOnly = true)
    public Page<Producto> listarFiltrados(CatalogoFiltros filtros, Pageable pageable) {
        return conBadges(productoRepository.findAll(filtros.especificacion(), pageable));
    }

    /** Solo asigna campos en memoria: el negocio ya viene en la consulta (grafo de entidad de findAll). */
    private Page<Producto> conBadges(Page<Producto> page) {
        page.iterator().forEachRemaining(this::poblarBadgeEmpresa);
        return page;
    }
}
