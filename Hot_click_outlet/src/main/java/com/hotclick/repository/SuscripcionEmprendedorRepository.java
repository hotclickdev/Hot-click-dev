package com.hotclick.repository;

import com.hotclick.model.Empresa;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

/** Consultas de la mensualidad opcional Emprendedor (V300); repositorio aparte para no tocar EmpresaRepository. */
public interface SuscripcionEmprendedorRepository extends Repository<Empresa, Long> {

    /** Emprendedor sano al que aún no se le marcó el inicio de cobro (la política revisa la fecha por negocio). */
    @Query("SELECT e.id FROM Empresa e WHERE e.planSaas = 'EMPRENDEDOR' AND e.estadoEmpresa = 'ACTIVO' "
         + "AND e.estadoPlan = 'ACTIVO' AND e.trialEmprendedorPos IS NULL "
         + "AND e.suscripcionEmprendedorCobroDesde IS NULL")
    List<Long> idsSinCobroIniciado();

    /** Emprendedor sano con cobro ya iniciado: candidatos a exigir pago al terminar los días gratis. */
    @Query("SELECT e.id FROM Empresa e WHERE e.planSaas = 'EMPRENDEDOR' AND e.estadoEmpresa = 'ACTIVO' "
         + "AND e.estadoPlan = 'ACTIVO' AND e.trialEmprendedorPos IS NULL "
         + "AND e.suscripcionEmprendedorCobroDesde IS NOT NULL AND e.suscripcionEmprendedorCobroDesde <= :hoy")
    List<Long> idsConCobroIniciado(@Param("hoy") LocalDate hoy);

    /** Escribe las fechas una sola vez: si ya había cobro_desde no toca nada (idempotente, sin carreras). */
    @Modifying
    @Query("UPDATE Empresa e SET e.suscripcionEmprendedorCobroDesde = :desde, e.suscripcionEmprendedorGratisHasta = :hasta "
         + "WHERE e.id = :id AND e.suscripcionEmprendedorCobroDesde IS NULL")
    int marcarInicioCobro(@Param("id") Long id, @Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);

    /** Cédulas (empresa) y identificaciones (usuarios) de un negocio, para detectar re-registros del mismo dueño. */
    @Query("SELECT u.identificacion FROM Usuario u WHERE u.empresa.id = :id AND u.identificacion IS NOT NULL")
    List<String> identificacionesDeUsuarios(@Param("id") Long id);

    /**
     * Otros negocios con alguna de esas cédulas que ya usaron el beneficio: cobro ya iniciado, o Emprendedor aprobado
     * antes (su mes de gracia ya corre). Solo cuenta; nunca devuelve ni registra la cédula.
     */
    @Query("SELECT COUNT(o) FROM Empresa o WHERE o.id <> :id AND (REPLACE(REPLACE(o.rucCedula, '-', ''), ' ', '') IN :claves "
         + "OR REPLACE(REPLACE(o.cedulaFiscal, '-', ''), ' ', '') IN :claves "
         + "OR REPLACE(REPLACE(o.cedulaJuridica, '-', ''), ' ', '') IN :claves) AND (o.suscripcionEmprendedorCobroDesde IS NOT NULL "
         + "OR (o.planSaas = 'EMPRENDEDOR' AND o.fechaAprobacion < :alta))")
    long otrosNegociosConCedulaConBeneficio(@Param("id") Long id, @Param("claves") java.util.Collection<String> claves,
                                            @Param("alta") java.time.LocalDateTime alta);

    /** Igual, pero por la identificación del propietario (usuario) de otros negocios. */
    @Query("SELECT COUNT(u) FROM Usuario u WHERE REPLACE(REPLACE(u.identificacion, '-', ''), ' ', '') IN :claves AND u.empresa IS NOT NULL "
         + "AND u.empresa.id <> :id AND (u.empresa.suscripcionEmprendedorCobroDesde IS NOT NULL "
         + "OR (u.empresa.planSaas = 'EMPRENDEDOR' AND u.empresa.fechaAprobacion < :alta))")
    long otrosPropietariosConBeneficio(@Param("id") Long id, @Param("claves") java.util.Collection<String> claves,
                                       @Param("alta") java.time.LocalDateTime alta);
}
