package com.hotclick.repository;

import com.hotclick.model.Suscripcion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SuscripcionRepository extends JpaRepository<Suscripcion, Long> {

    Optional<Suscripcion> findTopByEmpresaIdAndEstadoOrderByFechaCreacionDesc(
            Long empresaId, String estado);

    @Query("SELECT s FROM Suscripcion s WHERE s.empresa.id = :empresaId " +
           "AND s.estado NOT IN ('CANCELADO', 'VENCIDO') " +
           "ORDER BY s.fechaCreacion DESC")
    Optional<Suscripcion> findActivaByEmpresaId(@Param("empresaId") Long empresaId);

    /**
     * Igual que {@link #findActivaByEmpresaId}, pero deja la empresa inicializada.
     * La reconciliación inmediata lee {@code estado_plan} cuando la sesión del repositorio ya cerró
     * ({@code open-in-view=false}). Sin el fetch, el proxy LAZY tira LazyInitializationException.
     */
    @Query("SELECT s FROM Suscripcion s JOIN FETCH s.empresa WHERE s.empresa.id = :empresaId " +
           "AND s.estado NOT IN ('CANCELADO', 'VENCIDO') " +
           "ORDER BY s.fechaCreacion DESC")
    Optional<Suscripcion> findActivaConEmpresaByEmpresaId(@Param("empresaId") Long empresaId);

    /**
     * Igual que {@link #findActivaByEmpresaId} pero como lista: no tira IncorrectResultSize si por una carrera hay más
     * de una suscripción no cancelada. Los caminos que crean suscripciones en ONVO la usan para detectarlo y avisar.
     */
    @Query("SELECT s FROM Suscripcion s WHERE s.empresa.id = :empresaId " +
           "AND s.estado NOT IN ('CANCELADO', 'VENCIDO') " +
           "ORDER BY s.fechaCreacion DESC, s.id DESC")
    List<Suscripcion> findActivasByEmpresaId(@Param("empresaId") Long empresaId);

    /**
     * Solo los ids de las suscripciones vigentes, sin cargar la entidad: quien necesita el lock carga la fila después
     * con {@link #findByIdForUpdate} y no recibe una instancia ya leída sin lock.
     */
    @Query("SELECT s.id FROM Suscripcion s WHERE s.empresa.id = :empresaId " +
           "AND s.estado NOT IN ('CANCELADO', 'VENCIDO') " +
           "ORDER BY s.fechaCreacion DESC, s.id DESC")
    List<Long> idsActivasByEmpresaId(@Param("empresaId") Long empresaId);

    Optional<Suscripcion> findByStripeSubscriptionId(String stripeSubscriptionId);

    Optional<Suscripcion> findByOnvoSubscriptionId(String onvoSubscriptionId);

    /** Cuántas filas tienen este id como suscripción ONVO vieja (reemplazada o pendiente de cancelar). */
    @Query("SELECT COUNT(s) FROM Suscripcion s WHERE s.onvoSubReemplazada = :id OR s.onvoSubPorCancelar = :id")
    long countConOnvoSubVieja(@Param("id") String onvoSubId);

    /** Un solo UPDATE: marca para revisión manual las filas con esta suscripción vieja que aún no lo estaban. */
    @Modifying
    @Transactional
    @Query("UPDATE Suscripcion s SET s.onvoRevisionManualDesde = :ahora"
        + " WHERE (s.onvoSubReemplazada = :id OR s.onvoSubPorCancelar = :id) AND s.onvoRevisionManualDesde IS NULL")
    int marcarRevisionManualPorSubVieja(@Param("id") String onvoSubId, @Param("ahora") java.time.LocalDateTime ahora);

    /** Fila con esta suscripción ONVO nueva pendiente de pago (subida a Negocio Plus), con lock de fila. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Suscripcion s WHERE s.onvoSubNuevaPendiente = :id")
    Optional<Suscripcion> findByOnvoSubNuevaPendienteForUpdate(@Param("id") String onvoSubId);

    Optional<Suscripcion> findByOnvoSubNuevaPendiente(String onvoSubId);

    /** Lock por id de fila (job de reemplazos vencidos). */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Suscripcion s WHERE s.id = :id")
    Optional<Suscripcion> findByIdForUpdate(@Param("id") Long id);

    /** Ids de filas con una suscripción nueva sin pagar creada antes de {@code limite}; acotado por página. */
    @Query("SELECT s.id FROM Suscripcion s WHERE s.onvoSubNuevaPendiente IS NOT NULL AND s.onvoSubNuevaDesde < :limite"
        + " ORDER BY s.onvoSubNuevaDesde")
    List<Long> idsReemplazoPendienteVencido(@Param("limite") java.time.LocalDateTime limite,
                                            org.springframework.data.domain.Pageable pagina);

    /** QA #536: el webhook de billing distingue un id ONVO sin fila local (rechazo de negocio, 2xx). */
    boolean existsByOnvoSubscriptionId(String onvoSubscriptionId);

    /** S-02 (C6 heredado): lock de fila al aplicar un pago ONVO verificado. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Suscripcion s WHERE s.onvoSubscriptionId = :id")
    Optional<Suscripcion> findByOnvoSubscriptionIdForUpdate(@Param("id") String onvoSubscriptionId);

    /**
     * S-054: otras filas del mismo negocio con una suscripción ONVO todavía no cancelada en local (por ejemplo la vieja
     * PAST_DUE o VENCIDO que quedó al pagar la suspensión con una suscripción nueva). Con lock y acotado por página.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Suscripcion s WHERE s.empresa.id = :empresaId AND s.id <> :idVigente"
        + " AND s.onvoSubscriptionId IS NOT NULL AND s.onvoSubscriptionId <> '' AND s.onvoSubscriptionId <> :onvoVigente"
        + " AND s.estado <> 'CANCELADO' ORDER BY s.id")
    List<Suscripcion> findOtrasOnvoNoCanceladasForUpdate(@Param("empresaId") Long empresaId,
                                                         @Param("idVigente") Long idVigente,
                                                         @Param("onvoVigente") String onvoVigente,
                                                         org.springframework.data.domain.Pageable pagina);


    /** Suscripciones vigentes (no canceladas/vencidas) con plan cargado — consola billing. */
    @Query("""
        SELECT s FROM Suscripcion s
        JOIN FETCH s.plan
        JOIN FETCH s.empresa
        WHERE s.estado NOT IN ('CANCELADO', 'VENCIDO')
        """)
    List<Suscripcion> findVigentesConPlanYEmpresa();

    /** Trials vencidos que aún están en estado TRIAL */
    @Query("SELECT s FROM Suscripcion s WHERE s.estado = 'TRIAL' AND s.trialEnd < :hoy")
    List<Suscripcion> findTrialsVencidos(@Param("hoy") LocalDate hoy);

    /** Suscripciones PAST_DUE con fecha_fin pasada */
    @Query("SELECT s FROM Suscripcion s WHERE s.estado = 'PAST_DUE' AND s.fechaFin < :hoy")
    List<Suscripcion> findPastDueVencidos(@Param("hoy") LocalDate hoy);

    // ── Batch methods para BillingRenewalScheduler ────────────────────────────

    /** IDs de empresas con trial vencido — leer ANTES del batch update para evicción de cache. */
    @Query("SELECT s.empresa.id FROM Suscripcion s WHERE s.estado = 'TRIAL' AND s.trialEnd < :hoy")
    List<Long> findEmpresaIdsTrialsVencidos(@Param("hoy") LocalDate hoy);

    /** Expira en un solo UPDATE todos los trials vencidos. */
    @Modifying
    @Transactional
    @Query("UPDATE Suscripcion s SET s.estado = 'VENCIDO' WHERE s.estado = 'TRIAL' AND s.trialEnd < :hoy")
    int expirarTrialsBatch(@Param("hoy") LocalDate hoy);

    /** IDs de empresas con PAST_DUE vencido — leer ANTES del batch update. */
    @Query("SELECT s.empresa.id FROM Suscripcion s WHERE s.estado = 'PAST_DUE' AND s.fechaFin < :hoy")
    List<Long> findEmpresaIdsPastDueVencidos(@Param("hoy") LocalDate hoy);

    /** Expira en un solo UPDATE todos los PAST_DUE vencidos. */
    @Modifying
    @Transactional
    @Query("UPDATE Suscripcion s SET s.estado = 'VENCIDO' WHERE s.estado = 'PAST_DUE' AND s.fechaFin < :hoy")
    int expirarPastDueBatch(@Param("hoy") LocalDate hoy);

    /** Auditor 5 S-03: suscripciones pagas con cancelación al vencer cuyo período ya terminó. */
    @Query("SELECT s.empresa.id FROM Suscripcion s WHERE s.cancelarAlVencer = true AND s.estado IN ('ACTIVO','PAST_DUE') AND s.fechaFin < :hoy")
    List<Long> findEmpresaIdsCanceladasVencidas(@Param("hoy") LocalDate hoy);

    /** Auditor 5 S-03: cierra en un UPDATE las cancelaciones al vencer cuyo período terminó. */
    @Modifying
    @Transactional
    @Query("UPDATE Suscripcion s SET s.estado = 'CANCELADO', s.cancelarAlVencer = false WHERE s.cancelarAlVencer = true AND s.estado IN ('ACTIVO','PAST_DUE') AND s.fechaFin < :hoy")
    int cerrarCanceladasVencidasBatch(@Param("hoy") LocalDate hoy);

    /** Seguridad B2: cuántos PAST_DUE vencidos quedan sin bajar mientras dura la pausa. */
    @Query("SELECT COUNT(s) FROM Suscripcion s WHERE s.estado = 'PAST_DUE' AND s.fechaFin < :limite")
    long countPastDueVencidos(@Param("limite") LocalDate limite);

    /**
     * Seguridad B1 + gracia escalonada: solo PAST_DUE con suscripción ONVO (onvoSubscriptionId no nulo),
     * los más viejos primero y de a un lote por corrida.
     */
    @Query("SELECT s FROM Suscripcion s WHERE s.estado = 'PAST_DUE' AND s.fechaFin < :limite"
        + " AND s.onvoSubscriptionId IS NOT NULL ORDER BY s.fechaFin ASC, s.id ASC")
    List<Suscripcion> findPastDueOnvoVencidos(@Param("limite") LocalDate limite,
                                             org.springframework.data.domain.Pageable lote);

    /**
     * PAST_DUE heredados (Stripe u otra pasarela previa) sin onvoSubscriptionId: RenovacionesSuscripcionService y el webhook Stripe
     * todavía los marcan. Se bajan por este camino, con la misma gracia escalonada.
     */
    @Query("SELECT s FROM Suscripcion s WHERE s.estado = 'PAST_DUE' AND s.fechaFin < :limite"
        + " AND s.onvoSubscriptionId IS NULL ORDER BY s.fechaFin ASC, s.id ASC")
    List<Suscripcion> findPastDueLegadoVencidos(@Param("limite") LocalDate limite,
                                               org.springframework.data.domain.Pageable lote);

    /** Seguridad MEDIO: baja atómica condicional; devuelve 0 si la fila ya no está PAST_DUE (p. ej. el webhook la activó). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("UPDATE Suscripcion s SET s.estado = 'VENCIDO' WHERE s.id = :id AND s.estado = 'PAST_DUE'")
    int marcarVencidoSiPastDue(@Param("id") Long id);

    /** P10-03: la empresa ya tuvo un trial alguna vez (el registro queda aunque expire o se cancele). */
    boolean existsByEmpresa_IdAndTrialEndIsNotNull(Long empresaId);

    /**
     * V265: historial de plan de pago. true si el negocio tuvo una suscripción de PYME o NEGOCIO_PLUS que llegó a
     * activarse (ACTIVO, PAST_DUE, CANCELADO o VENCIDO). La fila conserva el plan aunque luego se degrade el negocio.
     */
    @Query("SELECT COUNT(s) > 0 FROM Suscripcion s WHERE s.empresa.id = :empresaId AND s.plan.nombre IN ('PYME', 'NEGOCIO_PLUS')"
        + " AND s.estado IN ('ACTIVO', 'PAST_DUE', 'CANCELADO', 'VENCIDO')")
    boolean tuvoPlanDePago(@Param("empresaId") Long empresaId);

    /**
     * V266: true si el negocio tuvo una suscripción de EMPRENDEDOR que llegó a activarse (ACTIVO, PAST_DUE, CANCELADO o
     * VENCIDO) con CUALQUIER proveedor (ONVO, Stripe legado u otro, con o sin onvo_subscription_id).
     */
    @Query("SELECT COUNT(s) > 0 FROM Suscripcion s WHERE s.empresa.id = :empresaId AND s.plan.nombre = 'EMPRENDEDOR'"
        + " AND s.estado IN ('ACTIVO', 'PAST_DUE', 'CANCELADO', 'VENCIDO')")
    boolean tuvoEmprendedorActivado(@Param("empresaId") Long empresaId);

    /** Admin: tiendas en periodo de gracia (mensualidad PAST_DUE), con empresa para listar. */
    @Query("SELECT s FROM Suscripcion s JOIN FETCH s.empresa WHERE s.estado = 'PAST_DUE' ORDER BY s.fechaFin ASC")
    List<Suscripcion> findPastDueConEmpresa();

    /** Admin: gracia con tope (lista acotada; el admin nunca pide sin límite). */
    @Query("SELECT s FROM Suscripcion s JOIN FETCH s.empresa WHERE s.estado = 'PAST_DUE' ORDER BY s.fechaFin ASC")
    List<Suscripcion> findPastDueConEmpresa(org.springframework.data.domain.Pageable page);

    /**
     * MEDIO-3: altas/cambios ONVO pendientes de confirmar, recientes (desde), sin revisión manual; acotado por página.
     * Incluye el alta del plan vigente sin plan pendiente solo si la empresa esta en REQUIERE_MEMBRESIA
     * o la fila esta incomplete/pending. Un TRIAL real no entra: no se hace GET por eso.
     */
    @Query("SELECT s FROM Suscripcion s JOIN FETCH s.empresa e WHERE s.onvoSubscriptionId IS NOT NULL"
        + " AND s.onvoSubPorCancelar IS NULL AND s.fechaActualizacion >= :desde"
        + " AND (s.planPendiente IS NOT NULL"
        + " OR (s.planPendiente IS NULL AND s.onvoSubNuevaPendiente IS NULL"
        + " AND (e.estadoPlan = 'REQUIERE_MEMBRESIA'"
        + " OR s.estado IN ('INCOMPLETE', 'PENDING', 'PENDIENTE'))))"
        + " ORDER BY s.fechaActualizacion DESC")
    List<Suscripcion> findOnvoPendientesRecientes(@Param("desde") java.time.LocalDateTime desde,
                                                  org.springframework.data.domain.Pageable page);

    /** Admin (anti N+1): suscripciones de un estado para varias empresas, más recientes primero. */
    @Query("SELECT s FROM Suscripcion s WHERE s.empresa.id IN :ids AND s.estado = :estado ORDER BY s.fechaCreacion DESC")
    List<Suscripcion> findByEmpresaIdsAndEstado(@Param("ids") java.util.Collection<Long> ids, @Param("estado") String estado);
}
