package com.hotclick.repository;

import com.hotclick.model.CarritoAbandonado;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface CarritoAbandonadoRepository extends JpaRepository<CarritoAbandonado, Long> {

    Optional<CarritoAbandonado> findFirstBySessionIdAndStatusOrderByCreatedAtDesc(String sessionId, String status);

    Optional<CarritoAbandonado> findByTokenRecuperacion(String tokenRecuperacion);

    @Query("SELECT c FROM CarritoAbandonado c WHERE c.status = :status AND COALESCE(c.updatedAt, c.createdAt) < :fecha")
    List<CarritoAbandonado> findByStatusAndUltimoMovimientoAntesDe(@Param("status") String status, @Param("fecha") LocalDateTime fecha);

    void deleteBySessionId(String sessionId);

    long countByEmailIgnoreCaseAndCreatedAtAfter(String email, LocalDateTime fecha);

    long countByStatusAndCreatedAtGreaterThanEqual(String status, LocalDateTime desde);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE CarritoAbandonado c SET c.status = :status, c.updatedAt = :ahora WHERE c.id = :id AND c.status = 'PENDIENTE'")
    int marcarEstadoSoloSiPendiente(@Param("id") Long id, @Param("status") String status, @Param("ahora") LocalDateTime ahora);
}
