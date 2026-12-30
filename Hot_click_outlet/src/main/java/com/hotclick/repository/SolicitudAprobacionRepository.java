package com.hotclick.repository;

import com.hotclick.model.SolicitudAprobacion;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface SolicitudAprobacionRepository extends JpaRepository<SolicitudAprobacion, Long> {

    /** Para resolverla: bloquea la fila hasta el commit, así dos revisores no la resuelven a la vez. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SolicitudAprobacion s WHERE s.id = :id")
    Optional<SolicitudAprobacion> findByIdForUpdate(@Param("id") Long id);

    List<SolicitudAprobacion> findByEstadoSolicitudOrderByFechaSolicitudDesc(String estadoSolicitud);

    List<SolicitudAprobacion> findByEmpresa_IdAndEstadoSolicitudOrderByFechaSolicitudDesc(
        Long empresaId, String estadoSolicitud
    );

    List<SolicitudAprobacion> findByEmpresa_IdOrderByFechaSolicitudDesc(Long empresaId);

    long countByEstadoSolicitud(String estadoSolicitud);

    long countByEmpresa_IdAndEstadoSolicitud(Long empresaId, String estadoSolicitud);

    long countByEstadoSolicitudAndTipoEntidad(String estadoSolicitud, String tipoEntidad);

    boolean existsByTipoEntidadAndIdEntidadAndEstadoSolicitud(
            String tipoEntidad, Long idEntidad, String estadoSolicitud);

    @Query("""
        SELECT s FROM SolicitudAprobacion s
        JOIN FETCH s.empresa
        LEFT JOIN FETCH s.usuarioPide
        WHERE s.estadoSolicitud = :estado AND s.tipoEntidad = :tipo
        ORDER BY s.fechaSolicitud DESC
        """)
    List<SolicitudAprobacion> findPendientesConEmpresa(
            @Param("estado") String estado, @Param("tipo") String tipo);

    /** Cierra las solicitudes de producto pendientes al aprobar la empresa (la aprobación del negocio las publica en bloque). */
    @Modifying
    @Query("UPDATE SolicitudAprobacion s SET s.estadoSolicitud = 'APROBADO', s.fechaResolucion = :ahora " +
           "WHERE s.empresa.id = :empresaId AND s.tipoEntidad = 'PRODUCTO' AND s.estadoSolicitud = 'PENDIENTE'")
    int aprobarPendientesProductoDeEmpresa(@Param("empresaId") Long empresaId, @Param("ahora") LocalDateTime ahora);
}
