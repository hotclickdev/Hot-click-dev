package com.hotclick.repository;

import com.hotclick.model.EnlacePagoOnvo;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EnlacePagoOnvoRepository extends JpaRepository<EnlacePagoOnvo, Long> {
    Optional<EnlacePagoOnvo> findByOnvoSessionId(String onvoSessionId);
    List<EnlacePagoOnvo> findByEmpresaIdOrderByCreadoEnDesc(Long empresaId, Pageable pageable);
    List<EnlacePagoOnvo> findByEmpresaIdAndEstado(Long empresaId, String estado);
    List<EnlacePagoOnvo> findByEmpresaIdAndFacturaNegocioIdAndEstado(Long empresaId, Long facturaNegocioId, String estado);
    List<EnlacePagoOnvo> findByEstadoOrderByCreadoEnAsc(String estado, Pageable pageable);

    /** Cierra como PAGADO solo si sigue CREADO: con dos entregas del webhook a la vez, una sola gana (retorna 1). */
    @Modifying
    @org.springframework.transaction.annotation.Transactional
    @Query("UPDATE EnlacePagoOnvo e SET e.estado = 'PAGADO', e.pagadoEn = :ahora, e.cerradoEn = :ahora "
        + "WHERE e.id = :id AND e.estado = 'CREADO'")
    int marcarPagado(@Param("id") Long id, @Param("ahora") LocalDateTime ahora);

    /** Cierra como CANCELADO solo si sigue CREADO: si otro hilo ya lo pagó o lo cerró, no se pisa (retorna 0). */
    @Modifying
    @org.springframework.transaction.annotation.Transactional
    @Query("UPDATE EnlacePagoOnvo e SET e.estado = 'CANCELADO', e.cerradoEn = :ahora "
        + "WHERE e.id = :id AND e.estado = 'CREADO'")
    int marcarCancelado(@Param("id") Long id, @Param("ahora") LocalDateTime ahora);
}
