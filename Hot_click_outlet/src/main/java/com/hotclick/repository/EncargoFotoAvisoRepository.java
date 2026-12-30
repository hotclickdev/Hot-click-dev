package com.hotclick.repository;

import com.hotclick.model.EncargoFotoAviso;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface EncargoFotoAvisoRepository extends JpaRepository<EncargoFotoAviso, Long> {

    List<EncargoFotoAviso> findBySolicitudIdInOrderByIdAsc(Collection<Long> solicitudIds);

    /** Reclama el aviso: solo una petición lo pasa a ENVIADO, así un doble clic no manda dos correos. */
    @Modifying
    @Query("UPDATE EncargoFotoAviso a SET a.estado = 'ENVIADO', a.enviadoEn = :ahora "
        + "WHERE a.id = :id AND a.estado = 'AUTORIZADO'")
    int reclamarEnvio(@Param("id") Long id, @Param("ahora") LocalDateTime ahora);

    /** El correo no salió: vuelve a quedar pendiente para reintentar. */
    @Modifying
    @Query("UPDATE EncargoFotoAviso a SET a.estado = 'AUTORIZADO', a.enviadoEn = NULL WHERE a.id = :id")
    int liberarEnvio(@Param("id") Long id);
}
