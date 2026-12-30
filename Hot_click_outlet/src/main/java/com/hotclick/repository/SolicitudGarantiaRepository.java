package com.hotclick.repository;

import com.hotclick.model.SolicitudGarantia;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SolicitudGarantiaRepository extends JpaRepository<SolicitudGarantia, Long> {

    @Query("SELECT s FROM SolicitudGarantia s " +
           "LEFT JOIN FETCH s.usuario u " +
           "LEFT JOIN FETCH s.producto pr " +
           "LEFT JOIN FETCH s.pedido p " +
           "WHERE s.usuario.id = :usuarioId AND s.estadoRegistro = 1 " +
           "ORDER BY s.fechaCreacion DESC")
    List<SolicitudGarantia> findByUsuarioIdActivas(@Param("usuarioId") Long usuarioId);

    @Query("SELECT s FROM SolicitudGarantia s " +
           "LEFT JOIN FETCH s.usuario u " +
           "LEFT JOIN FETCH s.producto pr " +
           "LEFT JOIN FETCH s.pedido p " +
           "WHERE s.estadoRegistro = 1 " +
           "ORDER BY s.fechaCreacion DESC")
    List<SolicitudGarantia> findAllActivas();

    /** Solo las solicitudes sobre productos del negocio indicado. */
    @Query("SELECT s FROM SolicitudGarantia s " +
           "LEFT JOIN FETCH s.usuario u " +
           "JOIN FETCH s.producto pr " +
           "LEFT JOIN FETCH s.pedido p " +
           "WHERE s.estadoRegistro = 1 AND pr.empresa.id = :empresaId " +
           "ORDER BY s.fechaCreacion DESC")
    List<SolicitudGarantia> findActivasByEmpresaId(@Param("empresaId") Long empresaId);

    /** Negocio dueño del producto de la solicitud (null si el producto no tiene negocio). */
    @Query("SELECT pr.empresa.id FROM SolicitudGarantia s JOIN s.producto pr WHERE s.id = :id")
    Long findEmpresaIdDeSolicitud(@Param("id") Long id);

    /** true si el comprador ya tiene una solicitud abierta (PENDIENTE o EN_REVISION) del mismo producto y pedido. */
    @Query("SELECT COUNT(s) > 0 FROM SolicitudGarantia s " +
           "WHERE s.usuario.id = :usuarioId AND s.producto.id = :productoId " +
           "AND s.estadoRegistro = 1 AND s.estado IN ('PENDIENTE', 'EN_REVISION') " +
           "AND ((:pedidoId IS NULL AND s.pedido IS NULL) OR (:pedidoId IS NOT NULL AND s.pedido.id = :pedidoId))")
    boolean existeAbierta(@Param("usuarioId") Long usuarioId,
                          @Param("productoId") Long productoId,
                          @Param("pedidoId") Long pedidoId);

    long countByEstadoAndEstadoRegistro(String estado, Integer estadoRegistro);
}
