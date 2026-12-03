package com.hotclick.repository;

import com.hotclick.model.ImagenModerada;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ImagenModeradaRepository extends JpaRepository<ImagenModerada, Long> {

    Optional<ImagenModerada> findByUuid(String uuid);

    Page<ImagenModerada> findByEstadoInOrderByCreadoEnAsc(Collection<String> estados, Pageable pageable);

    /** Último veredicto ya resuelto para los mismos bytes: evita pagar dos veces por la misma foto. */
    Optional<ImagenModerada> findFirstBySha256AndEstadoInOrderByIdDesc(String sha256, Collection<String> estados);

    /** Claves públicas que ya tienen fila (una sola consulta para la re-moderación, sin N+1). */
    @Query("SELECT i.clavePublica FROM ImagenModerada i WHERE i.clavePublica IS NOT NULL")
    java.util.Set<String> clavesPublicasRegistradas();

    long countByEstado(String estado);

    /** Fila más reciente de una imagen del bucket público (índice ix_imagen_clave_publica). */
    Optional<ImagenModerada> findFirstByClavePublicaOrderByIdDesc(String clavePublica);

    /** Fila de una foto guardada en el bucket privado (cuarentena o foto privada de solicitud). */
    Optional<ImagenModerada> findFirstByClaveCuarentenaOrderByIdDesc(String claveCuarentena);

    /**
     * Fotos de producto ya publicadas (las ~470 de antes del filtro). Se usa solo para la re-moderación
     * manual; filtra por el prefijo del bucket público para no tocar URLs de terceros.
     */
    @Query(value = """
        SELECT DISTINCT url FROM (
            SELECT url_imagen AS url FROM hot_click_producto_imagen_tb
            UNION
            SELECT imagen_principal_url AS url FROM hot_click_producto_tb
        ) t
        WHERE url LIKE CONCAT(:prefijo, '%')
        ORDER BY url
        """, nativeQuery = true)
    List<String> urlsDeProductosConPrefijo(@Param("prefijo") String prefijo);
}
