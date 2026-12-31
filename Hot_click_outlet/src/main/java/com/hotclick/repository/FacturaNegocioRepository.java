package com.hotclick.repository;

import com.hotclick.model.FacturaNegocio;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Facturas que cada negocio le emite a HotClick (V262). Toda lectura del negocio va filtrada por su empresa. */
@Repository
public interface FacturaNegocioRepository extends JpaRepository<FacturaNegocio, Long> {

    /** Aislamiento: el registro de otro negocio no existe para este (el controlador responde 404). */
    Optional<FacturaNegocio> findByIdAndEmpresaId(Long id, Long empresaId);

    Optional<FacturaNegocio> findByEmpresaIdAndPeriodoDesdeAndPeriodoHasta(Long empresaId, LocalDate desde, LocalDate hasta);

    Page<FacturaNegocio> findByEmpresaIdOrderByPeriodoDesdeDesc(Long empresaId, Pageable pageable);

    boolean existsByClaveXmlAndIdNot(String claveXml, Long id);

    /** Lista del ADMIN con filtros opcionales por estado y por inicio de quincena. */
    @Query("""
        SELECT f FROM FacturaNegocio f
        WHERE (:estado IS NULL OR f.estado = :estado)
          AND (:desde IS NULL OR f.periodoDesde = :desde)
          AND (:empresaId IS NULL OR f.empresaId = :empresaId)
        ORDER BY f.periodoDesde DESC, f.empresaId ASC
        """)
    Page<FacturaNegocio> buscarAdmin(@Param("estado") String estado, @Param("desde") LocalDate desde,
                                     @Param("empresaId") Long empresaId, Pageable pageable);

    /** Plazo vencido sin factura aceptada: PENDIENTE o RECHAZADA pasan a VENCIDA. No cobra nada. */
    @Modifying
    @Query("""
        UPDATE FacturaNegocio f SET f.estado = 'VENCIDA', f.fechaActualizacion = :ahora, f.version = f.version + 1
        WHERE f.estado IN ('PENDIENTE', 'RECHAZADA') AND f.fechaLimite < :hoy
        """)
    int marcarVencidas(@Param("hoy") LocalDate hoy, @Param("ahora") LocalDateTime ahora);

    /**
     * Recordatorios automáticos: facturas adeudadas con el plazo vencido, debajo del tope y sin recordatorio desde
     * {@code corte}. Lectura de plataforma (job), no de un negocio.
     */
    @Query("""
        SELECT f FROM FacturaNegocio f
        WHERE f.estado IN ('PENDIENTE', 'RECHAZADA', 'VENCIDA') AND f.fechaLimite < :hoy
          AND f.recordatorios < :tope AND (f.ultimoRecordatorio IS NULL OR f.ultimoRecordatorio <= :corte)
        ORDER BY f.fechaLimite ASC, f.id ASC
        """)
    List<FacturaNegocio> candidatasRecordatorio(@Param("hoy") LocalDate hoy, @Param("tope") int tope,
                                                @Param("corte") LocalDateTime corte, Pageable pageable);

    /**
     * Reserva atómica del recordatorio: repite las condiciones, así dos corridas a la vez no avisan dos veces la misma
     * factura (la segunda ya no cumple {@code ultimoRecordatorio <= corte}). Las reservadas quedan con {@code ahora}.
     */
    @Modifying
    @Transactional
    @Query("""
        UPDATE FacturaNegocio f SET f.recordatorios = f.recordatorios + 1, f.ultimoRecordatorio = :ahora,
            f.fechaActualizacion = :ahora, f.version = f.version + 1
        WHERE f.id IN :ids AND f.estado IN ('PENDIENTE', 'RECHAZADA', 'VENCIDA') AND f.fechaLimite < :hoy
          AND f.recordatorios < :tope AND (f.ultimoRecordatorio IS NULL OR f.ultimoRecordatorio <= :corte)
        """)
    int reservarRecordatorio(@Param("ids") Collection<Long> ids, @Param("ahora") LocalDateTime ahora,
                             @Param("hoy") LocalDate hoy, @Param("tope") int tope, @Param("corte") LocalDateTime corte);

    /** Cuáles de {@code ids} reservó esta corrida (su {@code ultimoRecordatorio} es exactamente {@code ahora}). */
    @Query("SELECT f.id FROM FacturaNegocio f WHERE f.id IN :ids AND f.ultimoRecordatorio = :ahora")
    List<Long> idsReservados(@Param("ids") Collection<Long> ids, @Param("ahora") LocalDateTime ahora);

    /**
     * "Facturas pendientes" del ADMIN agrupadas por negocio: [empresaId, cantidad, monto, vencidas, límite más viejo,
     * recordatorios máximos]. Lectura de plataforma (solo ADMIN).
     */
    @Query("""
        SELECT f.empresaId, COUNT(f), COALESCE(SUM(f.montoCrc), 0),
               SUM(CASE WHEN f.fechaLimite < :hoy THEN 1 ELSE 0 END), MIN(f.fechaLimite), MAX(f.recordatorios)
        FROM FacturaNegocio f
        WHERE f.estado IN ('PENDIENTE', 'RECHAZADA', 'VENCIDA')
        GROUP BY f.empresaId
        ORDER BY COALESCE(SUM(f.montoCrc), 0) DESC, f.empresaId ASC
        """)
    List<Object[]> pendientesPorNegocio(@Param("hoy") LocalDate hoy, Pageable pageable);

    /** Totales de lo adeudado de las quincenas dentro de [desde, hasta]: [facturas, negocios, monto]. */
    @Query("""
        SELECT COUNT(f), COUNT(DISTINCT f.empresaId), COALESCE(SUM(f.montoCrc), 0)
        FROM FacturaNegocio f
        WHERE f.estado IN ('PENDIENTE', 'RECHAZADA', 'VENCIDA')
          AND f.periodoDesde >= :desde AND f.periodoHasta <= :hasta
        """)
    List<Object[]> totalesAdeudados(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);
}
