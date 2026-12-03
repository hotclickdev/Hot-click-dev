package com.hotclick.repository;

import com.hotclick.model.ProductoImagen;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProductoImagenRepository extends JpaRepository<ProductoImagen, Long> {

    List<ProductoImagen> findByProductoIdOrderByPosicionAsc(Long productoId);

    /** Solo las URLs de las fotos del producto (filtro de imágenes: las ya guardadas se aceptan). */
    @org.springframework.data.jpa.repository.Query(
        "SELECT i.urlImagen FROM ProductoImagen i WHERE i.producto.id = :productoId")
    List<String> urlsDeProducto(@org.springframework.data.repository.query.Param("productoId") Long productoId);

    Optional<ProductoImagen> findByProductoIdAndEsPrincipalTrue(Long productoId);
}
