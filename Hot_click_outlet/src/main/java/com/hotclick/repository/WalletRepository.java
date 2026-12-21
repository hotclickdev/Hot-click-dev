package com.hotclick.repository;

import com.hotclick.model.Wallet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface WalletRepository extends JpaRepository<Wallet, Long> {

    Optional<Wallet> findByEmpresaId(Long empresaId);

    /**
     * F3b-011: bloquea la fila de la billetera ({@code SELECT … FOR UPDATE}) hasta el fin de la transacción.
     * Serializa los retiros/liquidaciones de una misma empresa: el segundo espera, y al seguir ve el payout
     * ya confirmado por el primero. Lock de fila de una sola transacción corta: válido con PgBouncer en
     * transaction mode (no es advisory lock ni variable de sesión). Vacío si la empresa no tiene billetera.
     */
    @Query(value = "SELECT fk_id_empresa FROM hot_click_wallet_tb WHERE fk_id_empresa = :empresaId FOR UPDATE",
           nativeQuery = true)
    Optional<Long> bloquearFila(@Param("empresaId") Long empresaId);

    /**
     * Crea la billetera de la empresa en cero si todavía no existe. {@code ON CONFLICT DO NOTHING}
     * no aborta la transacción en PostgreSQL y funciona en H2 (modo PostgreSQL) de los tests.
     */
    @Modifying
    @Query(value = """
        INSERT INTO hot_click_wallet_tb
            (fk_id_empresa, saldo_disponible, saldo_retenido, total_acreditado, total_retirado, saldo_adeudado,
             ultima_actualizacion)
        VALUES
            (:empresaId, 0, 0, 0, 0, 0, NOW())
        ON CONFLICT DO NOTHING
        """, nativeQuery = true)
    int crearSiNoExiste(@Param("empresaId") Long empresaId);

    /**
     * Acredita monto al saldo_disponible de forma atómica (UPDATE de una fila, seguro en PgBouncer).
     * Antes era un UPSERT con {@code ON CONFLICT … DO UPDATE SET saldo_disponible = saldo_disponible + …}
     * que en PostgreSQL fallaba con «column reference "saldo_disponible" is ambiguous» (QA-B02-5).
     * Devuelve las filas actualizadas (1 si la billetera existe).
     *
     * <p>F3b-001: si el negocio tiene deuda ({@code saldo_adeudado}), la venta la paga primero y solo el
     * resto llega al disponible. Las expresiones del SET leen los valores previos de la fila (SQL estándar).
     */
    @Modifying
    @Query(value = """
        UPDATE hot_click_wallet_tb
           SET saldo_disponible     = hot_click_wallet_tb.saldo_disponible
                                      + GREATEST(:monto - hot_click_wallet_tb.saldo_adeudado, 0),
               saldo_adeudado       = GREATEST(hot_click_wallet_tb.saldo_adeudado - :monto, 0),
               total_acreditado     = hot_click_wallet_tb.total_acreditado + :monto,
               ultima_actualizacion = NOW()
         WHERE fk_id_empresa = :empresaId
        """, nativeQuery = true)
    int sumarAcreditado(@Param("empresaId") Long empresaId, @Param("monto") Long monto);

    /**
     * Mueve monto de saldo_disponible a saldo_retenido (reserva para payout pendiente).
     * Lanza excepción si saldo_disponible < monto (CHECK en BD lo captura).
     */
    @Modifying
    @Query(value = """
        UPDATE hot_click_wallet_tb
           SET saldo_disponible    = saldo_disponible    - :monto,
               saldo_retenido      = saldo_retenido      + :monto,
               ultima_actualizacion = NOW()
         WHERE fk_id_empresa = :empresaId
           AND saldo_disponible >= :monto
        """, nativeQuery = true)
    int retenerParaPayout(@Param("empresaId") Long empresaId, @Param("monto") Long monto);

    /**
     * Confirma el payout: reduce saldo_retenido y aumenta total_retirado.
     * Guard AND saldo_retenido >= :monto: segunda línea de defensa si el
     * SELECT FOR UPDATE en WalletService.aprobarPayout no fuera suficiente.
     * Devuelve filas afectadas: 0 = inconsistencia detectada (lanzar excepción).
     */
    @Modifying
    @Query(value = """
        UPDATE hot_click_wallet_tb
           SET saldo_retenido      = saldo_retenido - :monto,
               total_retirado      = total_retirado + :monto,
               ultima_actualizacion = NOW()
         WHERE fk_id_empresa = :empresaId
           AND saldo_retenido >= :monto
        """, nativeQuery = true)
    int confirmarPayout(@Param("empresaId") Long empresaId, @Param("monto") Long monto);

    /**
     * Rechaza el payout: lo retenido paga primero la deuda del negocio ({@code saldo_adeudado}) y solo el resto
     * vuelve a saldo_disponible (misma regla que {@link #sumarAcreditado}). Sin esto, un retiro rechazado tras un
     * reembolso dejaba disponible dinero que HotClick ya devolvió al comprador.
     * Devuelve filas afectadas: 0 = lo retenido no alcanza, inconsistencia (lanzar excepción).
     */
    @Modifying
    @Query(value = """
        UPDATE hot_click_wallet_tb
           SET saldo_disponible     = saldo_disponible + GREATEST(:monto - saldo_adeudado, 0),
               saldo_adeudado       = GREATEST(saldo_adeudado - :monto, 0),
               saldo_retenido       = saldo_retenido - :monto,
               ultima_actualizacion = NOW()
         WHERE fk_id_empresa = :empresaId
           AND saldo_retenido >= :monto
        """, nativeQuery = true)
    int liberarRetencion(@Param("empresaId") Long empresaId, @Param("monto") Long monto);

    /**
     * Resta una devolución del saldo disponible. Solo si alcanza (el CHECK de la tabla prohíbe saldos negativos);
     * devuelve 0 filas si no alcanza y quien llama registra la deuda con {@link #adeudarFaltante}.
     */
    @Modifying
    @Query(value = """
        UPDATE hot_click_wallet_tb
           SET saldo_disponible     = saldo_disponible - :monto,
               ultima_actualizacion = NOW()
         WHERE fk_id_empresa = :empresaId AND saldo_disponible >= :monto
        """, nativeQuery = true)
    int restarDisponible(@Param("empresaId") Long empresaId, @Param("monto") Long monto);

    /**
     * F3b-001: la devolución no alcanza con el disponible (el negocio ya retiró ese dinero). Se toma todo el
     * disponible y lo que falta queda como deuda visible en {@code saldo_adeudado}, que se cobra de las
     * próximas ventas ({@link #sumarAcreditado}). Llamar con la fila bloqueada ({@link #bloquearFila}).
     */
    @Modifying
    @Query(value = """
        UPDATE hot_click_wallet_tb
           SET saldo_adeudado       = saldo_adeudado + (:monto - saldo_disponible),
               saldo_disponible     = 0,
               ultima_actualizacion = NOW()
         WHERE fk_id_empresa = :empresaId AND saldo_disponible < :monto
        """, nativeQuery = true)
    int adeudarFaltante(@Param("empresaId") Long empresaId, @Param("monto") Long monto);

    /** Lee el saldo_disponible actual en una sola consulta (sin cargar la entidad entera). */
    @Query("SELECT w.saldoDisponible FROM Wallet w WHERE w.empresaId = :empresaId")
    Optional<Long> findSaldoDisponible(@Param("empresaId") Long empresaId);
}
