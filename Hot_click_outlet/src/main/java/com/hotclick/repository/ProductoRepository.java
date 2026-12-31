package com.hotclick.repository;

import com.hotclick.model.Producto;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProductoRepository extends JpaRepository<Producto, Long>, JpaSpecificationExecutor<Producto> {

    /**
     * Catálogo público filtrado: trae negocio, bodega, categoría y marca en la misma consulta (sin N+1 por fila;
     * esta ruta no tiene caché). Spring aplica el grafo a la consulta de datos y no al conteo.
     */
    @Override
    @EntityGraph(attributePaths = {"empresa", "bodega", "categoria", "marca"})
    Page<Producto> findAll(Specification<Producto> spec, Pageable pageable);

    /** SEC-02: empresa duenia del producto, sin cargar la entidad. */
    /**
     * Catálogo del bot de Telegram del comprador: SOLO productos de la empresa, activos, visibles, con stock
     * disponible (stockActual - stockReservado > 0), sin «a cotizar» ni personalizados (se cobran a ₡ distintos).
     */
    @Query("SELECT p FROM Producto p WHERE p.empresa.id = :empresaId AND p.estado = 1 AND p.visibleCatalogo = true "
         + "AND (p.vendido IS NULL OR p.vendido = false) AND (p.esPersonalizado IS NULL OR p.esPersonalizado = false) "
         + "AND p.precioVenta IS NOT NULL AND p.precioVenta > 0 AND (p.stockActual - COALESCE(p.stockReservado, 0)) > 0 "
         + "ORDER BY p.nombreProducto, p.id")
    Page<Producto> catalogoTelegram(@Param("empresaId") Long empresaId, Pageable pageable);

    @Query("SELECT p.empresa.id FROM Producto p WHERE p.id = :id")
    Optional<Long> findEmpresaIdByProductoId(@Param("id") Long id);

    /**
     * Bloquea el producto hasta el commit, para leer y cambiar su stock sin que otro lo cambie en medio.
     * Con varios productos usar {@link #findAllByIdsForUpdate}, que los bloquea en orden de id.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Producto p WHERE p.id = :id")
    Optional<Producto> findByIdForUpdate(@Param("id") Long id);

    /** F30 — Batch lock: carga todos los productos en un solo SELECT FOR UPDATE.
     *  P-05: ORDER BY id para que todas las transacciones tomen los locks en el mismo orden (sin deadlock). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Producto p WHERE p.id IN :ids ORDER BY p.id")
    List<Producto> findAllByIdsForUpdate(@Param("ids") List<Long> ids);

    /** BAJO-A (#429): como {@link #findAllByIdsForUpdate}, pero el dueño se filtra en la propia consulta:
     *  nunca se bloquean filas de otro negocio. Mismo ORDER BY id (sin deadlocks). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Producto p WHERE p.id IN :ids AND p.empresa.id = :empresaId ORDER BY p.id")
    List<Producto> findAllByIdsAndEmpresaForUpdate(@Param("ids") List<Long> ids, @Param("empresaId") Long empresaId);

    /** Producto solo si pertenece al negocio indicado (IDOR entre negocios: otro dueño = no encontrado). */
    @Query("SELECT p FROM Producto p WHERE p.id = :id AND p.empresa.id = :empresaId")
    Optional<Producto> findByIdAndEmpresaId(@Param("id") Long id, @Param("empresaId") Long empresaId);

    /** Cuántos de los ids son productos del negocio (para rechazar ids ajenos o inexistentes). */
    @Query("SELECT COUNT(p) FROM Producto p WHERE p.id IN :ids AND p.empresa.id = :empresaId")
    long contarPorIdsYEmpresa(@Param("ids") java.util.Collection<Long> ids, @Param("empresaId") Long empresaId);

    Optional<Producto> findBySku(String sku);

    @Query("SELECT COALESCE(MAX(p.numeroLocal), 0) FROM Producto p WHERE p.empresa.id = :empresaId")
    int maxNumeroLocalByEmpresaId(@Param("empresaId") Long empresaId);

    /** Retorna fk_id_empresa sin cargar el objeto Producto completo. Safe con LAZY empresa. */
    @Query("SELECT p.empresa.id FROM Producto p WHERE p.id = :id")
    Optional<Long> findEmpresaIdById(@Param("id") Long id);

    /** Dueños de un lote, sin lock. El producto sin empresa no aparece (JPQL hace inner join). */
    @Query("SELECT p.id AS id, p.empresa.id AS empresaId FROM Producto p WHERE p.id IN :ids ORDER BY p.id")
    List<DuenoProducto> findDuenoByIds(@Param("ids") List<Long> ids);

    interface DuenoProducto {
        Long getId();
        Long getEmpresaId();
    }

    /** Claves (SKU / código de barras) ya usadas por el negocio, para deduplicar importaciones masivas. Incluye archivados. */
    @Query("SELECT p.id AS id, p.sku AS sku, p.barcode AS barcode, p.estado AS estado FROM Producto p "
         + "WHERE p.empresa.id = :empresaId AND p.sku IN :skus")
    List<ClaveProducto> findClavesPorSkus(@Param("empresaId") Long empresaId, @Param("skus") java.util.Collection<String> skus);

    @Query("SELECT p.id AS id, p.sku AS sku, p.barcode AS barcode, p.estado AS estado FROM Producto p "
         + "WHERE p.empresa.id = :empresaId AND p.barcode IN :barcodes")
    List<ClaveProducto> findClavesPorBarcodes(@Param("empresaId") Long empresaId, @Param("barcodes") java.util.Collection<String> barcodes);

    interface ClaveProducto {
        Long getId();
        String getSku();
        String getBarcode();
        Integer getEstado();
    }

    Optional<Producto> findByBarcode(String barcode);

    @Query("SELECT p FROM Producto p WHERE p.empresa.id = :empresaId AND p.barcode = :barcode AND p.estado = 1")
    Optional<Producto> findByEmpresaIdAndBarcode(@Param("empresaId") Long empresaId, @Param("barcode") String barcode);

    @Query("SELECT p FROM Producto p WHERE p.empresa.id = :empresaId AND p.barcode = :barcode")
    Optional<Producto> findAnyByEmpresaIdAndBarcode(@Param("empresaId") Long empresaId, @Param("barcode") String barcode);

    /** Igual que findByEmpresaIdAndBarcode, con lock pesimista para no reusar copias viejas en asignaciones concurrentes. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Producto p WHERE p.empresa.id = :empresaId AND p.barcode = :barcode AND p.estado = 1")
    Optional<Producto> findByEmpresaIdAndBarcodeForUpdate(@Param("empresaId") Long empresaId, @Param("barcode") String barcode);

    /** Igual que findAnyByEmpresaIdAndBarcode, con lock pesimista antes de reactivar un producto inactivo. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Producto p WHERE p.empresa.id = :empresaId AND p.barcode = :barcode")
    Optional<Producto> findAnyByEmpresaIdAndBarcodeForUpdate(@Param("empresaId") Long empresaId, @Param("barcode") String barcode);

    /** Bloqueo en lote por (empresa, barcodes) y en orden de id: mismo orden que ventas y otras asignaciones (sin deadlock). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Producto p WHERE p.empresa.id = :empresaId AND p.barcode IN :barcodes ORDER BY p.id")
    List<Producto> findAllByEmpresaIdAndBarcodesForUpdate(@Param("empresaId") Long empresaId,
                                                          @Param("barcodes") java.util.Collection<String> barcodes);

    /** Otras filas de producto (mismo modelo, distinto color) para mostrar como swatches: del negocio de la
     *  ficha y solo lo que el catálogo público mostraría (CatalogoPublicoGate: activo, visible, sin vender). */
    @Query("SELECT p FROM Producto p LEFT JOIN p.empresa e "
         + "WHERE p.grupoVarianteId = :grupo "
         + "AND ((:empresaId IS NULL AND e IS NULL) OR e.id = :empresaId) "
         + "AND " + com.hotclick.catalogo.CatalogoPublicoGate.JPQL_PRODUCTO + " "
         + "AND (e IS NULL OR (" + com.hotclick.catalogo.CatalogoPublicoGate.JPQL_LISTADO + ")) "
         + "ORDER BY p.id")
    List<Producto> findVariantesPublicasDelGrupo(
        @Param("grupo") String grupoVarianteId, @Param("empresaId") Long empresaId);

    /** Variantes del grupo en el negocio de la ficha, sin el gate público de empresa (dueño o ADMIN). */
    @Query("SELECT p FROM Producto p LEFT JOIN p.empresa e "
         + "WHERE p.grupoVarianteId = :grupo "
         + "AND ((:empresaId IS NULL AND e IS NULL) OR e.id = :empresaId) "
         + "AND " + com.hotclick.catalogo.CatalogoPublicoGate.JPQL_PRODUCTO + " "
         + "ORDER BY p.id")
    List<Producto> findVariantesDelGrupo(
        @Param("grupo") String grupoVarianteId, @Param("empresaId") Long empresaId);

    @Query("SELECT p FROM Producto p WHERE p.estado = 1 AND p.empresa.id = :empresaId " +
           "AND (LOWER(p.nombreProducto) LIKE LOWER(CONCAT('%',:q,'%')) OR p.sku = :q OR p.barcode = :q)")
    List<Producto> buscarPorTextoOCodigoEnEmpresa(
            @Param("q") String q, @Param("empresaId") Long empresaId, Pageable pageable);

    Page<Producto> findByEstado(Integer estado, Pageable pageable);

    /** Catálogo público: solo negocios aprobados y visibles (sin tienda propia de plataforma). */
    @Query(nativeQuery = true, value =
        "SELECT p.* FROM hot_click_producto_tb p " +
        "INNER JOIN hot_click_empresa_tb e ON p.fk_id_empresa = e.id_empresa " +
        "WHERE p.fk_id_estado = :estado " +
        "AND p.visible_catalogo = TRUE " +
        "AND p.vendido = FALSE " +
        "AND e.estado_empresa = 'ACTIVO' AND e.visibilidad_publica = TRUE AND e.es_prueba = FALSE AND (e.estado_plan IS NULL OR e.estado_plan <> 'REQUIERE_MEMBRESIA') " +
        "ORDER BY p.id_producto DESC",
        countQuery =
        "SELECT COUNT(*) FROM hot_click_producto_tb p " +
        "INNER JOIN hot_click_empresa_tb e ON p.fk_id_empresa = e.id_empresa " +
        "WHERE p.fk_id_estado = :estado " +
        "AND p.visible_catalogo = TRUE " +
        "AND p.vendido = FALSE " +
        "AND e.estado_empresa = 'ACTIVO' AND e.visibilidad_publica = TRUE AND e.es_prueba = FALSE AND (e.estado_plan IS NULL OR e.estado_plan <> 'REQUIERE_MEMBRESIA')")
    Page<Producto> findByEstadoAndEmpresaAprobada(@Param("estado") Integer estado, Pageable pageable);

    Page<Producto> findByEstadoAndStockActualGreaterThan(Integer estado, Integer stock, Pageable pageable);

    Page<Producto> findByCategoriaIdAndEstado(Long categoriaId, Integer estado, Pageable pageable);

    Page<Producto> findByCategoriaIdAndEstadoAndStockActualGreaterThan(Long categoriaId, Integer estado, Integer stock, Pageable pageable);

    Page<Producto> findByMarcaIdAndEstadoAndStockActualGreaterThan(Long marcaId, Integer estado, Integer stock, Pageable pageable);

    Page<Producto> findByBodegaIdAndEstado(Long bodegaId, Integer estado, Pageable pageable);

    /**
     * Productos activos (publicados o pausados) por bodega, en una sola consulta agrupada.
     * Devuelve filas {idBodega, cantidad}; las bodegas sin productos no aparecen.
     */
    @Query("SELECT p.bodega.id, COUNT(p) FROM Producto p WHERE p.bodega.id IN :bodegaIds AND p.estado = :estado "
         + "GROUP BY p.bodega.id")
    List<Object[]> contarPorBodega(@Param("bodegaIds") java.util.Collection<Long> bodegaIds,
                                   @Param("estado") Integer estado);

    List<Producto> findByAdminClienteIdAndEstado(Long adminId, Integer estado);

    Page<Producto> findByNombreProductoContainingIgnoreCaseAndEstado(String nombre, Integer estado, Pageable pageable);

    @Query("SELECT p FROM Producto p WHERE p.stockActual <= p.stockMinimo AND p.estado = 1")
    List<Producto> findProductosConStockBajo();

    @Query("SELECT COUNT(p) FROM Producto p WHERE p.stockActual <= p.stockMinimo AND p.estado = 1")
    long countProductosConStockBajo();

    List<Producto> findByEsUnicoTrueAndVendidoFalseAndEstado(Integer estado);

    List<Producto> findByDestacadoTrueAndEstado(Integer estado);

    List<Producto> findByEnCarruselTrueAndEstadoOrderByOrdenCarruselAsc(Integer estado);

    // ── Versiones filtradas para catálogo público (excluyen negocios no aprobados/invisibles) ──

    @Query(nativeQuery = true, value =
        "SELECT p.* FROM hot_click_producto_tb p " +
        "INNER JOIN hot_click_empresa_tb e ON p.fk_id_empresa = e.id_empresa " +
        "WHERE p.destacado = TRUE AND p.fk_id_estado = :estado AND p.stock_actual > 0 " +
        "AND p.visible_catalogo = TRUE AND p.vendido = FALSE " +
        "AND e.estado_empresa = 'ACTIVO' AND e.visibilidad_publica = TRUE AND e.es_prueba = FALSE AND (e.estado_plan IS NULL OR e.estado_plan <> 'REQUIERE_MEMBRESIA') AND e.tienda_pausada = FALSE")
    List<Producto> findDestacadosPublicos(@Param("estado") Integer estado);

    /** Foto de portada de un negocio del carrusel: primera foto de su catálogo público (destacados primero). */
    @Query("SELECT p.imagenPrincipalUrl FROM Producto p WHERE p.empresa.id = :empresaId AND p.empresa.esPrueba = false AND p.estado = 1 "
        + "AND p.visibleCatalogo = true AND p.stockActual > 0 AND p.vendido = false "
        + "AND p.imagenPrincipalUrl IS NOT NULL AND p.imagenPrincipalUrl <> '' ORDER BY p.destacado DESC, p.id DESC")
    List<String> findFotosCatalogoPublico(@Param("empresaId") Long empresaId, Pageable pageable);

    @Query(nativeQuery = true, value =
        "SELECT p.* FROM hot_click_producto_tb p " +
        "INNER JOIN hot_click_empresa_tb e ON p.fk_id_empresa = e.id_empresa " +
        "WHERE p.en_carrusel = TRUE AND p.fk_id_estado = :estado " +
        "AND p.visible_catalogo = TRUE AND p.vendido = FALSE " +
        "AND e.estado_empresa = 'ACTIVO' AND e.visibilidad_publica = TRUE AND e.es_prueba = FALSE AND (e.estado_plan IS NULL OR e.estado_plan <> 'REQUIERE_MEMBRESIA') " +
        "ORDER BY p.orden_carrusel ASC NULLS LAST")
    List<Producto> findCarruselPublico(@Param("estado") Integer estado);

    @Query(nativeQuery = true, value =
        "SELECT p.* FROM hot_click_producto_tb p " +
        "INNER JOIN hot_click_empresa_tb e ON p.fk_id_empresa = e.id_empresa " +
        "WHERE p.fk_id_marca = :marcaId AND p.fk_id_estado = :estado AND p.stock_actual > 0 " +
        "AND p.visible_catalogo = TRUE AND p.vendido = FALSE " +
        "AND e.estado_empresa = 'ACTIVO' AND e.visibilidad_publica = TRUE AND e.es_prueba = FALSE AND (e.estado_plan IS NULL OR e.estado_plan <> 'REQUIERE_MEMBRESIA') AND e.tienda_pausada = FALSE " +
        "ORDER BY p.fecha_creacion DESC NULLS LAST, p.id_producto DESC",
        countQuery =
        "SELECT COUNT(*) FROM hot_click_producto_tb p " +
        "INNER JOIN hot_click_empresa_tb e ON p.fk_id_empresa = e.id_empresa " +
        "WHERE p.fk_id_marca = :marcaId AND p.fk_id_estado = :estado AND p.stock_actual > 0 " +
        "AND p.visible_catalogo = TRUE AND p.vendido = FALSE " +
        "AND e.estado_empresa = 'ACTIVO' AND e.visibilidad_publica = TRUE AND e.es_prueba = FALSE AND (e.estado_plan IS NULL OR e.estado_plan <> 'REQUIERE_MEMBRESIA') AND e.tienda_pausada = FALSE")
    Page<Producto> findByMarcaPublico(@Param("marcaId") Long marcaId, @Param("estado") Integer estado, Pageable pageable);

    @Query(nativeQuery = true, value =
        "SELECT p.* FROM hot_click_producto_tb p " +
        "INNER JOIN hot_click_empresa_tb e ON p.fk_id_empresa = e.id_empresa " +
        "WHERE p.fk_id_categoria = :catId AND p.fk_id_estado = :estado " +
        "AND p.visible_catalogo = TRUE AND p.vendido = FALSE " +
        "AND e.estado_empresa = 'ACTIVO' AND e.visibilidad_publica = TRUE AND e.es_prueba = FALSE AND (e.estado_plan IS NULL OR e.estado_plan <> 'REQUIERE_MEMBRESIA') " +
        "ORDER BY p.id_producto DESC",
        countQuery =
        "SELECT COUNT(*) FROM hot_click_producto_tb p " +
        "INNER JOIN hot_click_empresa_tb e ON p.fk_id_empresa = e.id_empresa " +
        "WHERE p.fk_id_categoria = :catId AND p.fk_id_estado = :estado " +
        "AND p.visible_catalogo = TRUE AND p.vendido = FALSE " +
        "AND e.estado_empresa = 'ACTIVO' AND e.visibilidad_publica = TRUE AND e.es_prueba = FALSE AND (e.estado_plan IS NULL OR e.estado_plan <> 'REQUIERE_MEMBRESIA')")
    Page<Producto> findByCategoriaPublico(@Param("catId") Long catId, @Param("estado") Integer estado, Pageable pageable);

    @Query(nativeQuery = true, value =
        "SELECT p.* FROM hot_click_producto_tb p " +
        "INNER JOIN hot_click_empresa_tb e ON p.fk_id_empresa = e.id_empresa " +
        "WHERE LOWER(p.nombre_producto) LIKE LOWER(CONCAT('%', REPLACE(REPLACE(:q, '%', ''), '_', ''), '%')) AND p.fk_id_estado = :estado " +
        "AND e.estado_empresa = 'ACTIVO' AND e.visibilidad_publica = TRUE AND e.es_prueba = FALSE AND (e.estado_plan IS NULL OR e.estado_plan <> 'REQUIERE_MEMBRESIA')",
        countQuery =
        "SELECT COUNT(*) FROM hot_click_producto_tb p " +
        "INNER JOIN hot_click_empresa_tb e ON p.fk_id_empresa = e.id_empresa " +
        "WHERE LOWER(p.nombre_producto) LIKE LOWER(CONCAT('%', REPLACE(REPLACE(:q, '%', ''), '_', ''), '%')) AND p.fk_id_estado = :estado " +
        "AND e.estado_empresa = 'ACTIVO' AND e.visibilidad_publica = TRUE AND e.es_prueba = FALSE AND (e.estado_plan IS NULL OR e.estado_plan <> 'REQUIERE_MEMBRESIA')")
    Page<Producto> findByNombrePublico(@Param("q") String q, @Param("estado") Integer estado, Pageable pageable);

    List<Producto> findByVisibleCatalogoTrueAndEstado(Integer estado, Pageable pageable);

    Long countByAdminClienteIdAndEstado(Long adminId, Integer estado);

    @Query("SELECT COUNT(p) FROM Producto p WHERE p.estado = 1")
    long countProductosActivos();

    @Query("SELECT p.categoria.nombreCategoria, COUNT(p) FROM Producto p WHERE p.estado = 1 GROUP BY p.categoria.nombreCategoria ORDER BY COUNT(p) DESC")
    List<Object[]> countPorCategoria();

    /** Categorías con productos en el catálogo público: mismo gate que findByEstadoAndEmpresaAprobada. */
    @Query(nativeQuery = true, value =
        "SELECT c.id_categoria, c.nombre_categoria, COUNT(p.id_producto), " +
        "COALESCE(MAX(c.imagen_url), MAX(p.imagen_principal_url)), c.slug, COUNT(DISTINCT p.fk_id_empresa) " +
        "FROM hot_click_producto_tb p " +
        "INNER JOIN hot_click_empresa_tb e ON p.fk_id_empresa = e.id_empresa " +
        "INNER JOIN hot_click_categoria_tb c ON p.fk_id_categoria = c.id_categoria " +
        "WHERE p.fk_id_estado = 1 " +
        "AND p.visible_catalogo = TRUE " +
        "AND p.vendido = FALSE " +
        "AND e.estado_empresa = 'ACTIVO' AND e.visibilidad_publica = TRUE AND e.es_prueba = FALSE AND (e.estado_plan IS NULL OR e.estado_plan <> 'REQUIERE_MEMBRESIA') " +
        "GROUP BY c.id_categoria, c.nombre_categoria, c.slug " +
        "ORDER BY COUNT(p.id_producto) DESC, c.nombre_categoria ASC")
    List<Object[]> contarCatalogoPublicoPorCategoria();

    @Modifying
    @Query("UPDATE Producto p SET p.estado = 0 WHERE p.fechaAgotado IS NOT NULL AND p.fechaAgotado < :limite AND p.estado = 1")
    int inactivarProductosAgotadosAntesDe(@Param("limite") LocalDateTime limite);

    /** Publica en el catálogo todos los productos activos de una empresa — se usa al aprobar el negocio. */
    @Modifying
    @Query("UPDATE Producto p SET p.visibleCatalogo = true " +
           "WHERE p.empresa.id = :empresaId AND p.estado = 1 AND p.visibleCatalogo = false")
    int publicarProductosDeEmpresa(@Param("empresaId") Long empresaId);

    /** Auto-pausa por reportes: UPDATE condicional para no chocar con @Version si dos personas reportan a la vez. */
    @Modifying
    @Query("UPDATE Producto p SET p.visibleCatalogo = false WHERE p.id = :id AND p.visibleCatalogo = true")
    int pausarCatalogoSiVisible(@Param("id") Long id);

    /** Productos activos con stock > 0 y visibles — feed Google Shopping (solo empresa aprobada). */
    @Query("SELECT p FROM Producto p LEFT JOIN FETCH p.marca JOIN p.empresa e "
        + "WHERE p.estado = 1 AND p.stockActual > 0 AND p.visibleCatalogo = true AND p.vendido = false "
        + "AND e.estadoEmpresa = 'ACTIVO' AND e.visibilidadPublica = true AND e.esPrueba = false AND (e.estadoPlan IS NULL OR e.estadoPlan <> 'REQUIERE_MEMBRESIA') ORDER BY p.id ASC")
    List<Producto> findParaFeed();

    /**
     * Productos activos y visibles para sitemap (solo empresa aprobada).
     * Sin JOIN FETCH: evita EntityNotFoundException por FKs rotas y carga más liviana;
     * el sitemap solo necesita id, título, imagen y fechas.
     */
    @Query("SELECT p FROM Producto p JOIN p.empresa e WHERE p.estado = 1 AND p.visibleCatalogo = true "
        + "AND p.vendido = false "
        + "AND e.estadoEmpresa = 'ACTIVO' AND e.visibilidadPublica = true AND e.esPrueba = false AND (e.estadoPlan IS NULL OR e.estadoPlan <> 'REQUIERE_MEMBRESIA') ORDER BY p.id ASC")
    List<Producto> findActivosVisibles();

    /** Fichas públicas de un sector (categoría global por slug). */
    @Query(nativeQuery = true, value =
        "SELECT p.id_producto, " +
        "COALESCE(NULLIF(trim(p.titulo_producto), ''), p.nombre_producto), " +
        "p.precio_venta, p.imagen_principal_url " +
        "FROM hot_click_producto_tb p " +
        "INNER JOIN hot_click_empresa_tb e ON e.id_empresa = p.fk_id_empresa " +
        "INNER JOIN hot_click_categoria_tb c ON c.id_categoria = p.fk_id_categoria " +
        "WHERE c.slug = :slug AND c.fk_id_empresa IS NULL AND c.fk_id_estado = 1 " +
        "AND p.fk_id_estado = 1 AND p.visible_catalogo = TRUE AND p.vendido = FALSE " +
        "AND e.estado_empresa = 'ACTIVO' AND e.visibilidad_publica = TRUE AND e.es_prueba = FALSE AND (e.estado_plan IS NULL OR e.estado_plan <> 'REQUIERE_MEMBRESIA') " +
        "ORDER BY p.id_producto DESC")
    List<Object[]> findProductosDeSector(@Param("slug") String slug, Pageable pageable);

    /** Productos activos sin publicación en Facebook — para el scheduler, paginado */
    @Query("SELECT p FROM Producto p WHERE p.estado = 1 AND NOT EXISTS (SELECT 1 FROM PublicacionFacebook fb WHERE fb.producto.id = p.id) ORDER BY p.id ASC")
    List<Producto> findActivosSinPublicacion(Pageable pageable);

    @Query("SELECT p FROM Producto p WHERE p.empresa.id = :empresaId AND p.estado = :estado")
    Page<Producto> findByEmpresaIdAndEstado(@Param("empresaId") Long empresaId, @Param("estado") Integer estado, Pageable pageable);

    /**
     * Catálogo público de una tienda por slug: solo visibles en catálogo, con stock.
     * Las consultas {@code findCatalogoPublicoByEmpresa*} filtran es_prueba también aquí (defensa en
     * profundidad, además del 404 de {@code SlugTenantInterceptor}): una tienda de prueba no lista productos.
     */
    @Query("SELECT p FROM Producto p WHERE p.empresa.id = :empresaId AND p.empresa.esPrueba = false AND p.estado = 1 " +
           "AND p.visibleCatalogo = true AND p.stockActual > 0 AND p.vendido = false ORDER BY p.id DESC")
    Page<Producto> findCatalogoPublicoByEmpresa(@Param("empresaId") Long empresaId, Pageable pageable);

    /** Búsqueda de texto en la tienda pública de un tenant. */
    @Query("SELECT p FROM Producto p WHERE p.empresa.id = :empresaId AND p.empresa.esPrueba = false AND p.estado = 1 " +
           "AND p.visibleCatalogo = true AND p.stockActual > 0 AND p.vendido = false " +
           "AND LOWER(p.nombreProducto) LIKE LOWER(CONCAT('%',:q,'%')) ORDER BY p.id DESC")
    Page<Producto> findCatalogoPublicoByEmpresaAndNombre(
            @Param("empresaId") Long empresaId, @Param("q") String q, Pageable pageable);

    /** Categorías con productos visibles en la tienda (propias o de plataforma): las que el filtro puede mostrar. */
    @Query("SELECT DISTINCT p.categoria FROM Producto p WHERE p.empresa.id = :empresaId AND p.empresa.esPrueba = false AND p.categoria IS NOT NULL " +
           "AND p.estado = 1 AND p.visibleCatalogo = true AND p.stockActual > 0 AND p.vendido = false")
    List<com.hotclick.model.Categoria> findCategoriasCatalogoPublico(@Param("empresaId") Long empresaId, Pageable pageable);

    /** Catálogo de una tienda filtrado por categoría. */
    @Query("SELECT p FROM Producto p WHERE p.empresa.id = :empresaId AND p.empresa.esPrueba = false AND p.categoria.id = :catId " +
           "AND p.estado = 1 AND p.visibleCatalogo = true AND p.stockActual > 0 AND p.vendido = false ORDER BY p.id DESC")
    Page<Producto> findCatalogoPublicoByEmpresaAndCategoria(
            @Param("empresaId") Long empresaId, @Param("catId") Long catId, Pageable pageable);

    /** Producto individual en tienda pública — valida que sea visible y tenga stock. */
    @Query("SELECT p FROM Producto p WHERE p.empresa.id = :empresaId AND p.empresa.esPrueba = false AND p.id = :id " +
           "AND p.estado = 1 AND p.visibleCatalogo = true")
    java.util.Optional<Producto> findProductoPublicoByEmpresaAndId(
            @Param("empresaId") Long empresaId, @Param("id") Long id);

    @Query("SELECT p FROM Producto p WHERE p.estado = 1 AND (p.stockActual IS NULL OR p.stockActual <= 0) AND p.empresa.id = :empresaId")
    List<Producto> findActivosSinStockByEmpresaId(@Param("empresaId") Long empresaId);

    @Query("SELECT p FROM Producto p WHERE p.estado = 1 AND (p.stockActual IS NULL OR p.stockActual <= 0)")
    List<Producto> findActivosSinStock();

    @Query("SELECT p FROM Producto p WHERE p.estado = 1 AND p.empresa.id = :empresaId")
    List<Producto> findActivosByEmpresaId(@Param("empresaId") Long empresaId);

    @Query("SELECT p FROM Producto p WHERE p.estado = 1")
    List<Producto> findAllActivos();

    @Query("SELECT COUNT(p) FROM Producto p WHERE p.empresa.id = :empresaId AND p.estado = 1")
    long countProductosActivosByEmpresaId(@Param("empresaId") Long empresaId);

    @Query("SELECT COUNT(p) FROM Producto p WHERE p.empresa.id = :empresaId AND p.stockActual <= p.stockMinimo AND p.estado = 1")
    long countProductosConStockBajoByEmpresaId(@Param("empresaId") Long empresaId);

    @Query("SELECT p.categoria.nombreCategoria, COUNT(p) FROM Producto p WHERE p.empresa.id = :empresaId AND p.estado = 1 GROUP BY p.categoria.nombreCategoria ORDER BY COUNT(p) DESC")
    List<Object[]> countPorCategoriaByEmpresaId(@Param("empresaId") Long empresaId);

    // ── Ofertas ──────────────────────────────────────────────────────────────

    @Query("SELECT p FROM Producto p WHERE p.categoria.id = :catId AND p.empresa.id = :empId AND p.estado = 1")
    List<Producto> findByCategoriaIdAndEmpresaId(@Param("catId") Long catId, @Param("empId") Long empId);

    @Query("SELECT p FROM Producto p WHERE p.categoria.id = :catId AND p.estado = 1")
    List<Producto> findByCategoriaId(@Param("catId") Long catId);

    @Query("SELECT p FROM Producto p WHERE p.enOferta = true AND p.visibleCatalogo = true AND p.empresa.id = :empId AND p.estado = 1")
    List<Producto> findByEnOfertaTrueAndEmpresaIdAndVisibleCatalogoTrue(@Param("empId") Long empId);

    @Query("SELECT p FROM Producto p JOIN p.empresa e WHERE p.enOferta = true AND p.visibleCatalogo = true AND p.estado = 1 AND p.vendido = false AND e.estadoEmpresa = 'ACTIVO' AND e.visibilidadPublica = true AND e.esPrueba = false AND (e.estadoPlan IS NULL OR e.estadoPlan <> 'REQUIERE_MEMBRESIA')")
    List<Producto> findByEnOfertaTrueAndVisibleCatalogoTrue();

    /** IDOR-10: mismo criterio que el catálogo público (activo, visible y negocio ACTIVO y público, o de plataforma). */
    @Query("SELECT COUNT(p) > 0 FROM Producto p LEFT JOIN p.empresa e WHERE p.id = :id AND p.estado = 1 "
        + "AND p.visibleCatalogo = TRUE AND (e IS NULL OR (e.estadoEmpresa = 'ACTIVO' AND e.visibilidadPublica = TRUE AND e.esPrueba = FALSE AND (e.estadoPlan IS NULL OR e.estadoPlan <> 'REQUIERE_MEMBRESIA')))")
    boolean esPublicable(@Param("id") Long id);

    /** Pausa de tienda: ¿algún producto del carrito es de una tienda pausada? (una sola consulta). */
    @Query(nativeQuery = true, value =
        "SELECT COUNT(*) FROM hot_click_producto_tb p " +
        "INNER JOIN hot_click_empresa_tb e ON p.fk_id_empresa = e.id_empresa " +
        "WHERE p.id_producto IN (:ids) AND e.tienda_pausada = TRUE")
    long contarDeTiendasPausadas(@Param("ids") java.util.Collection<Long> ids);
}
