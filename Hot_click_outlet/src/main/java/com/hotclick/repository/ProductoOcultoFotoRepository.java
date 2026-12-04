package com.hotclick.repository;

import com.hotclick.model.ImagenModerada;
import com.hotclick.model.ProductoOcultoFoto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/** Todas las operaciones van por lote (IN): ninguna consulta por producto ni por foto. */
@Repository
public interface ProductoOcultoFotoRepository extends JpaRepository<ProductoOcultoFoto, Long> {

    /** Fotos rechazadas que mantienen oculto al producto (ocultamientos vigentes). Una consulta. */
    @Query("""
        SELECT i FROM ImagenModerada i WHERE i.id IN (
            SELECT o.imagenId FROM ProductoOcultoFoto o WHERE o.productoId = :productoId AND o.restauradoEn IS NULL)
        """)
    List<ImagenModerada> fotosQueLoOcultan(@Param("productoId") Long productoId);

    /** Productos con un ocultamiento vigente causado por esta foto. */
    @Query("SELECT DISTINCT o.productoId FROM ProductoOcultoFoto o WHERE o.imagenId = :imagenId AND o.restauradoEn IS NULL")
    List<Long> productosOcultosPorFoto(@Param("imagenId") Long imagenId);

    /** De estos productos, los que todavía tienen algún ocultamiento vigente. */
    @Query("SELECT DISTINCT o.productoId FROM ProductoOcultoFoto o WHERE o.productoId IN (:ids) AND o.restauradoEn IS NULL")
    List<Long> conOcultamientoVigente(@Param("ids") Collection<Long> productoIds);

    /**
     * Productos visibles en el catálogo que usan esta foto (principal o galería). La foto se reconoce por su URL
     * pública o por la URL "en revisión" del filtro ({@code /api/public/imagenes/{uuid}}, relativa o absoluta).
     */
    @Query(value = """
        SELECT DISTINCT p.id_producto FROM hot_click_producto_tb p
        LEFT JOIN hot_click_producto_imagen_tb i ON i.fk_id_producto = p.id_producto
        WHERE p.visible_catalogo = TRUE
          AND (p.imagen_principal_url IN (:urls) OR i.url_imagen IN (:urls)
               OR p.imagen_principal_url LIKE CONCAT('%', :rutaRevision)
               OR i.url_imagen LIKE CONCAT('%', :rutaRevision))
        """, nativeQuery = true)
    List<Long> productosVisiblesConFoto(@Param("urls") Collection<String> urls,
                                        @Param("rutaRevision") String rutaRevision);

    /** Bloquea (FOR UPDATE) los productos de la lista que siguen visibles y devuelve sus ids. */
    @Query(value = "SELECT id_producto FROM hot_click_producto_tb "
        + "WHERE id_producto IN (:ids) AND visible_catalogo = TRUE FOR UPDATE", nativeQuery = true)
    List<Long> bloquearVisibles(@Param("ids") Collection<Long> productoIds);

    /** Oculta los productos que estaban visibles. Sube la versión del optimistic lock. */
    @Modifying
    @Query(value = "UPDATE hot_click_producto_tb SET visible_catalogo = FALSE, version = version + 1 "
        + "WHERE id_producto IN (:ids) AND visible_catalogo = TRUE", nativeQuery = true)
    int ocultarTodos(@Param("ids") Collection<Long> productoIds);

    /** Vuelve a mostrar los productos que este flujo había ocultado. */
    @Modifying
    @Query(value = "UPDATE hot_click_producto_tb SET visible_catalogo = TRUE, version = version + 1 "
        + "WHERE id_producto IN (:ids) AND visible_catalogo = FALSE", nativeQuery = true)
    int mostrarTodos(@Param("ids") Collection<Long> productoIds);

    /** Guarda un ocultamiento vigente por producto, con el motivo del rechazo. Un solo INSERT. */
    @Modifying
    @Query(value = """
        INSERT INTO hot_click_producto_oculto_foto_tb (fk_id_producto, fk_id_imagen, motivo, oculto_en)
        SELECT id_producto, :imagenId, CAST(:motivo AS VARCHAR(200)), now()
        FROM hot_click_producto_tb WHERE id_producto IN (:ids)
        """, nativeQuery = true)
    int registrarOcultos(@Param("ids") Collection<Long> productoIds, @Param("imagenId") Long imagenId,
                         @Param("motivo") String motivo);

    /** Cierra los ocultamientos vigentes de una foto (el admin la aprobó). */
    @Modifying
    @Query("UPDATE ProductoOcultoFoto o SET o.restauradoEn = :ahora, o.restauradoPor = :actor "
        + "WHERE o.imagenId = :imagenId AND o.restauradoEn IS NULL")
    int cerrarPorFoto(@Param("imagenId") Long imagenId, @Param("actor") String actor,
                      @Param("ahora") LocalDateTime ahora);

    /** Cierra los ocultamientos vigentes de un producto causados por estas fotos (el vendedor las quitó). */
    @Modifying
    @Query("UPDATE ProductoOcultoFoto o SET o.restauradoEn = :ahora, o.restauradoPor = :actor "
        + "WHERE o.productoId = :productoId AND o.imagenId IN (:imagenIds) AND o.restauradoEn IS NULL")
    int cerrarDeProducto(@Param("productoId") Long productoId, @Param("imagenIds") Collection<Long> imagenIds,
                         @Param("actor") String actor, @Param("ahora") LocalDateTime ahora);
}
