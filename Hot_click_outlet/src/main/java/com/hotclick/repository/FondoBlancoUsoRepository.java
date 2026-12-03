package com.hotclick.repository;

import com.hotclick.model.FondoBlancoUso;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public interface FondoBlancoUsoRepository extends JpaRepository<FondoBlancoUso, Long> {

    Optional<FondoBlancoUso> findByEmpresaIdAndAnioAndMes(Long empresaId, Integer anio, Integer mes);

    /** Reserva atómica: suma 1 solo si todavía queda cupo. Devuelve 1 si reservó, 0 si no. */
    @Modifying
    @Transactional
    @Query("UPDATE FondoBlancoUso u SET u.usados = u.usados + 1 "
        + "WHERE u.empresaId = :empresaId AND u.anio = :anio AND u.mes = :mes AND u.usados < :limite")
    int reservar(@Param("empresaId") Long empresaId, @Param("anio") Integer anio,
                 @Param("mes") Integer mes, @Param("limite") Integer limite);

    /** Devuelve un cupo reservado (el trabajo falló o el servicio no respondió). Nunca baja de 0. */
    @Modifying
    @Transactional
    @Query("UPDATE FondoBlancoUso u SET u.usados = u.usados - 1 "
        + "WHERE u.empresaId = :empresaId AND u.anio = :anio AND u.mes = :mes AND u.usados > 0")
    int devolver(@Param("empresaId") Long empresaId, @Param("anio") Integer anio, @Param("mes") Integer mes);
}
