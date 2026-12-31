package com.hotclick.repository;

import com.hotclick.model.RutaEntrega;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface RutaEntregaRepository extends JpaRepository<RutaEntrega, Long> {

    Optional<RutaEntrega> findByTokenHash(String tokenHash);

    /** Rutas creadas desde la fecha dada (activas y recientes), la más nueva primero. */
    @Query("SELECT r FROM RutaEntrega r WHERE r.creadaEn >= :desde ORDER BY r.creadaEn DESC, r.id DESC")
    List<RutaEntrega> recientes(@Param("desde") LocalDateTime desde);
}
