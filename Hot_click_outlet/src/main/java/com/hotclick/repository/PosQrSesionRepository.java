package com.hotclick.repository;

import com.hotclick.model.PosQrSesion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface PosQrSesionRepository extends JpaRepository<PosQrSesion, Long> {

    Optional<PosQrSesion> findByToken(String token);

    /**
     * Sesión con la empresa ya cargada, para servicios sin transacción (open-in-view=false) que leen
     * {@code getEmpresa().getEstadoEmpresa()} sin tocar un proxy LAZY (F2-09).
     */
    @Query("SELECT s FROM PosQrSesion s LEFT JOIN FETCH s.empresa WHERE s.token = :token")
    Optional<PosQrSesion> findByTokenConEmpresa(@Param("token") String token);

    Optional<PosQrSesion> findByStripeSessionId(String stripeSessionId);

    java.util.List<PosQrSesion> findByEstadoAndStripeSessionIdStartingWith(String estado, String prefijo);

    Optional<PosQrSesion> findByPedidoId(Long pedidoId);

    /**
     * D-738: cobros QR pagados después del cierre de su turno (no entraron en ese cuadre). Solo lectura.
     * Quedan fuera las ventas anuladas, devueltas o canceladas y los cobros de prueba.
     */
    @Query("""
        SELECT new com.hotclick.dto.VentaFueraDeCierreDTO(
            t.id, t.fechaCierre, s.fechaPago, s.metodoPago, s.total, p.numeroPedido)
        FROM PosQrSesion s
        JOIN s.turno t
        LEFT JOIN Pedido p ON p.id = s.pedidoId
        WHERE s.empresa.id = :empresaId AND t.empresa.id = :empresaId
          AND s.estado = 'PAGADO' AND t.estado = 'CERRADO' AND s.fechaPago > t.fechaCierre
          AND (p.id IS NULL OR (p.esPrueba = false
               AND COALESCE(p.estadoPedido, '') NOT IN ('ANULADO', 'DEVUELTO', 'CANCELADO')))
        ORDER BY s.fechaPago DESC
        """)
    java.util.List<com.hotclick.dto.VentaFueraDeCierreDTO> findPagadasFueraDeCierre(
        @Param("empresaId") Long empresaId, org.springframework.data.domain.Pageable pagina);

    /**
     * Reclama la sesión para cerrar la venta: devuelve 1 solo a la primera transacción
     * (webhook, consulta de estado o confirmación SINPE); las demás esperan el lock y ven 0.
     * Escribe PAGADO porque {@code chk_pos_qr_estado} no admite otro estado intermedio; si la venta
     * falla, el rollback la devuelve a PENDIENTE.
     */
    @Modifying
    @Query("UPDATE PosQrSesion s SET s.estado = 'PAGADO' WHERE s.id = :id AND s.estado = 'PENDIENTE'")
    int reclamarParaCompletar(@Param("id") Long id);

    /**
     * La caja cancela solo si la sesión sigue PENDIENTE en la base. Devuelve 0 si un pago la cerró después de
     * leerla; la fila queda bloqueada hasta el final de la transacción, así que un pago posterior ya la ve cerrada.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE PosQrSesion s SET s.estado = 'CANCELADO' WHERE s.id = :id AND s.estado = 'PENDIENTE'")
    int cancelarSiPendiente(@Param("id") Long id);

    boolean existsByOnvoEventoId(String onvoEventoId);

    /** Registra el eventId del webhook ONVO que cerró la sesión (una sola vez). */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE PosQrSesion s SET s.onvoEventoId = :ev WHERE s.id = :id AND s.onvoEventoId IS NULL")
    int registrarEventoOnvo(@Param("id") Long id, @Param("ev") String eventId);

    /** ALTO 2: cobrada sin stock para entregar: estado REEMBOLSO_PENDIENTE (no es venta), sin pedido. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE PosQrSesion s SET s.estado = 'REEMBOLSO_PENDIENTE', s.reembolsoPendiente = true, s.fechaPago = :fecha WHERE s.id = :id AND s.pedidoId IS NULL")
    int marcarReembolsoPendiente(@Param("id") Long id, @Param("fecha") java.time.LocalDateTime fecha);

    /**
     * A1 (PR 927): liga el id de pasarela (checkout o intent ONVO) solo si la sesión sigue PENDIENTE, sin pedido de
     * tienda y con el mismo id que se leyó antes de llamar a ONVO ({@code previo}; "" = sin id). Devuelve 0 si otro
     * pedido concurrente ya lo cambió: quien llama expira o cancela lo que acaba de crear en ONVO.
     */
    @org.springframework.transaction.annotation.Transactional
    @Modifying(flushAutomatically = true)
    @Query("""
        UPDATE PosQrSesion s SET s.stripeSessionId = :nuevo, s.metodoPago = :metodo, s.fechaExpiracion = :expira
        WHERE s.id = :id AND s.estado = 'PENDIENTE' AND s.pedidoId IS NULL
          AND COALESCE(s.stripeSessionId, '') = :previo""")
    int ligarPasarelaSiSinCambios(@Param("id") Long id, @Param("previo") String previo, @Param("nuevo") String nuevo,
                                  @Param("metodo") String metodo, @Param("expira") LocalDateTime expira);

    /**
     * M1 (PR 927): cobro con tarjeta que llegó cuando la sesión ya estaba cancelada o vencida. Solo marca la bandera
     * de reembolso (no cambia el estado ni crea venta) para que la caja y soporte lo vean.
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE PosQrSesion s SET s.reembolsoPendiente = true WHERE s.id = :id AND s.reembolsoPendiente = false")
    int marcarSoloReembolsoPendiente(@Param("id") Long id);

    /** ALTO 2: suelta la marca de reserva una sola vez; quien recibe 1 devuelve las unidades. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE PosQrSesion s SET s.stockReservado = false WHERE s.id = :id AND s.stockReservado = true")
    int soltarReserva(@Param("id") Long id);

    /** ALTO 2: reservas a liberar — sesión cerrada sin venta o reserva vencida. */
    @Query("""
        SELECT s FROM PosQrSesion s WHERE s.stockReservado = true AND s.estado <> 'PAGADO'
          AND (s.estado IN ('EXPIRADO','CANCELADO') OR s.reservaExpira < :ahora)
        """)
    java.util.List<PosQrSesion> reservasALiberar(@Param("ahora") LocalDateTime ahora);

    @Modifying
    @Query("""
        UPDATE PosQrSesion s SET s.estado = 'EXPIRADO',
          s.receptorFacturaTipo = NULL, s.receptorFacturaIdentificacion = NULL,
          s.receptorFacturaNombre = NULL, s.receptorFacturaCorreo = NULL
        WHERE s.estado = 'PENDIENTE' AND s.fechaExpiracion < :ahora
        """)
    int expirarSesionesVencidas(@Param("ahora") LocalDateTime ahora);

    /** MEDIO 3: QR pendientes que hoy retienen stock de la empresa. */
    @Query("SELECT COUNT(s) FROM PosQrSesion s WHERE s.empresa.id = :empresaId AND s.estado = 'PENDIENTE' AND s.stockReservado = true")
    long contarPendientesConReserva(@org.springframework.data.repository.query.Param("empresaId") Long empresaId);
}
