package com.hotclick.repository;

import com.hotclick.model.ImagenModeracionEvento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface ImagenModeracionEventoRepository extends JpaRepository<ImagenModeracionEvento, Long> {

    List<ImagenModeracionEvento> findByImagenIdOrderByIdAsc(Long imagenId);

    /** Un evento del sistema por producto ("producto #id" + sufijo), en un solo INSERT. */
    @Modifying
    @Query(value = """
        INSERT INTO hot_click_imagen_moderacion_evento_tb (fk_id_imagen, actor, accion, detalle, creado_en)
        SELECT :imagenId, 'sistema', CAST(:accion AS VARCHAR(30)),
               CONCAT('producto #', id_producto, CAST(:sufijo AS VARCHAR(200))), now()
        FROM hot_click_producto_tb WHERE id_producto IN (:ids)
        """, nativeQuery = true)
    int registrarPorProducto(@Param("ids") Collection<Long> productoIds, @Param("imagenId") Long imagenId,
                             @Param("accion") String accion, @Param("sufijo") String sufijo);
}
