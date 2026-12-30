package com.hotclick.repository;

import com.hotclick.model.ReporteProducto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ReporteProductoRepository extends JpaRepository<ReporteProducto, Long> {

    long countByEstado(String estado);

    long countByProducto_IdAndEstado(Long productoId, String estado);

    Optional<ReporteProducto> findFirstByProducto_IdAndUsuario_IdAndEstadoOrderByIdDesc(
        Long productoId, Long usuarioId, String estado);

    @Query("""
        SELECT COUNT(DISTINCT r.usuario.id) FROM ReporteProducto r
        WHERE r.producto.id = :productoId AND r.estado = :estado
        AND r.usuario IS NOT NULL
        """)
    long countDistinctPersonasPendientes(@Param("productoId") Long productoId, @Param("estado") String estado);

    @Query("""
        SELECT r FROM ReporteProducto r
        LEFT JOIN FETCH r.producto p
        LEFT JOIN FETCH r.usuario
        WHERE r.estado = :estado
        ORDER BY r.fechaCreacion DESC
        """)
    List<ReporteProducto> findByEstadoConProducto(@Param("estado") String estado);
}
