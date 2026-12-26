package com.hotclick.repository;

import com.hotclick.model.ProductoOcasion;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ProductoOcasionRepository extends JpaRepository<ProductoOcasion, ProductoOcasion.Pk> {

    /**
     * Mismas condiciones del catálogo público (negocio aprobado y visible, producto activo, visible, con stock) y,
     * como en las vitrinas de destacados y contenido, sin tiendas pausadas (su página responde 410). Un negocio sin
     * slug tampoco sale: no tiene página a la que enlazar.
     */
    String PUBLICO =
        "p.fk_id_estado = 1 AND p.visible_catalogo = TRUE AND p.vendido = FALSE AND p.stock_actual > 0 AND "
        + com.hotclick.catalogo.CatalogoPublicoGate.SQL_LISTADO + " AND e.tienda_pausada = FALSE AND e.slug IS NOT NULL";

    /** Misma regla que {@code OrderPricingService.precioEfectivo}: la oferta aplica si está activa y 0 < oferta < venta. */
    String OFERTA_VIGENTE = "(p.en_oferta = TRUE AND p.precio_oferta IS NOT NULL AND p.precio_oferta > 0 "
        + "AND p.precio_oferta < p.precio_venta)";

    /** Producto «a cotizar»: su precio_venta es un relleno (₡1) y no se muestra. */
    String A_COTIZAR = "(p.es_personalizado = TRUE AND UPPER(p.modo_precio_personalizado) = 'COTIZACION')";

    @Query(nativeQuery = true,
        value = "SELECT p.id_producto AS id, COALESCE(NULLIF(trim(p.titulo_producto), ''), p.nombre_producto) AS nombre, "
            + "CASE WHEN " + A_COTIZAR + " THEN NULL WHEN " + OFERTA_VIGENTE + " THEN p.precio_oferta "
            + "ELSE p.precio_venta END AS precio, "
            + "CASE WHEN " + A_COTIZAR + " THEN NULL WHEN " + OFERTA_VIGENTE + " THEN p.precio_venta "
            + "ELSE NULL END AS precioAnterior, "
            + "CASE WHEN " + A_COTIZAR + " THEN TRUE ELSE FALSE END AS cotizar, "
            + "p.imagen_principal_url AS imagenUrl, e.slug AS negocioSlug, "
            + "COALESCE(NULLIF(e.nombre_comercial, ''), e.nombre_empresa) AS negocioNombre "
            + "FROM hot_click_producto_ocasion_tb po "
            + "JOIN hot_click_producto_tb p ON p.id_producto = po.fk_id_producto "
            + "JOIN hot_click_empresa_tb e ON e.id_empresa = p.fk_id_empresa "
            + "WHERE po.fk_id_ocasion = :ocasionId AND " + PUBLICO + " ORDER BY p.id_producto DESC",
        countQuery = "SELECT COUNT(*) FROM hot_click_producto_ocasion_tb po "
            + "JOIN hot_click_producto_tb p ON p.id_producto = po.fk_id_producto "
            + "JOIN hot_click_empresa_tb e ON e.id_empresa = p.fk_id_empresa "
            + "WHERE po.fk_id_ocasion = :ocasionId AND " + PUBLICO)
    Page<OcasionProductoFila> productosPublicos(@Param("ocasionId") Long ocasionId, Pageable pageable);

    @Query(nativeQuery = true,
        value = "SELECT e.slug AS slug, COALESCE(NULLIF(e.nombre_comercial, ''), e.nombre_empresa) AS nombre, "
            + "e.logo_url AS logoUrl, e.categoria_negocio AS categoria, COUNT(p.id_producto) AS productos "
            + "FROM hot_click_producto_ocasion_tb po "
            + "JOIN hot_click_producto_tb p ON p.id_producto = po.fk_id_producto "
            + "JOIN hot_click_empresa_tb e ON e.id_empresa = p.fk_id_empresa "
            + "WHERE po.fk_id_ocasion = :ocasionId AND " + PUBLICO
            + " GROUP BY e.id_empresa, e.slug, e.nombre_comercial, e.nombre_empresa, e.logo_url, e.categoria_negocio "
            + "ORDER BY COUNT(p.id_producto) DESC, e.id_empresa ASC",
        countQuery = "SELECT COUNT(DISTINCT e.id_empresa) FROM hot_click_producto_ocasion_tb po "
            + "JOIN hot_click_producto_tb p ON p.id_producto = po.fk_id_producto "
            + "JOIN hot_click_empresa_tb e ON e.id_empresa = p.fk_id_empresa "
            + "WHERE po.fk_id_ocasion = :ocasionId AND " + PUBLICO)
    Page<OcasionNegocioFila> negociosPublicos(@Param("ocasionId") Long ocasionId, Pageable pageable);

    @Modifying
    @Query("DELETE FROM ProductoOcasion po WHERE po.productoId = :productoId")
    void borrarDeProducto(@Param("productoId") Long productoId);

    /** Solo ocasiones activas: una desactivada ni se muestra al administrador ni ocupa cupo. */
    @Query("SELECT po FROM ProductoOcasion po, Ocasion o WHERE o.id = po.ocasionId AND o.activo = TRUE "
        + "AND po.productoId = :productoId")
    List<ProductoOcasion> activasDeProducto(@Param("productoId") Long productoId);

    @Query("SELECT o.slug FROM ProductoOcasion po, Ocasion o WHERE o.id = po.ocasionId AND o.activo = TRUE "
        + "AND po.productoId = :productoId ORDER BY o.orden, o.id")
    List<String> slugsDeProducto(@Param("productoId") Long productoId);
}
