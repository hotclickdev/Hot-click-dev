package com.hotclick.repository;

import com.hotclick.model.ProductoOcultoFoto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface ProductoOcultoFotoRepository extends JpaRepository<ProductoOcultoFoto, Long> {

    /** Ocultamientos vigentes de un producto. */
    List<ProductoOcultoFoto> findByProductoIdAndRestauradoEnIsNull(Long productoId);

    /** Ocultamientos vigentes causados por una foto. */
    List<ProductoOcultoFoto> findByImagenIdAndRestauradoEnIsNull(Long imagenId);

    boolean existsByProductoIdAndRestauradoEnIsNull(Long productoId);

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

    /** Oculta el producto solo si estaba visible (devuelve 1 si lo ocultó). Sube la versión del optimistic lock. */
    @Modifying
    @Query(value = "UPDATE hot_click_producto_tb SET visible_catalogo = FALSE, version = version + 1 "
        + "WHERE id_producto = :id AND visible_catalogo = TRUE", nativeQuery = true)
    int ocultarSiVisible(@Param("id") Long productoId);

    /** Vuelve a mostrar un producto que este flujo había ocultado. */
    @Modifying
    @Query(value = "UPDATE hot_click_producto_tb SET visible_catalogo = TRUE, version = version + 1 "
        + "WHERE id_producto = :id AND visible_catalogo = FALSE", nativeQuery = true)
    int mostrar(@Param("id") Long productoId);
}
