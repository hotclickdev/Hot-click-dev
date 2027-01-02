package com.hotclick.repository;

import com.hotclick.model.EnlacePagoOnvo;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EnlacePagoOnvoRepository extends JpaRepository<EnlacePagoOnvo, Long> {
    Optional<EnlacePagoOnvo> findByOnvoSessionId(String onvoSessionId);

    /** Claim atómico del pago: solo un hilo pasa el enlace a PAGADO; los demás reciben 0. */
    @Modifying
    @Transactional
    @Query("UPDATE EnlacePagoOnvo e SET e.estado = 'PAGADO', e.pagadoEn = :ahora, e.cerradoEn = :ahora"
        + " WHERE e.onvoSessionId = :onvoSessionId AND e.estado <> 'PAGADO'")
    int reclamarPago(@Param("onvoSessionId") String onvoSessionId, @Param("ahora") LocalDateTime ahora);
    List<EnlacePagoOnvo> findByEmpresaIdOrderByCreadoEnDesc(Long empresaId, Pageable pageable);
    List<EnlacePagoOnvo> findByEmpresaIdAndEstado(Long empresaId, String estado);
    List<EnlacePagoOnvo> findByEmpresaIdAndFacturaNegocioIdAndEstado(Long empresaId, Long facturaNegocioId, String estado);
    List<EnlacePagoOnvo> findByEstadoOrderByCreadoEnAsc(String estado, Pageable pageable);
}
