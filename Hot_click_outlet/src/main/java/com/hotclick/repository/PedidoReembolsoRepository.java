package com.hotclick.repository;

import com.hotclick.model.PedidoReembolso;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PedidoReembolsoRepository extends JpaRepository<PedidoReembolso, Long> {

    Optional<PedidoReembolso> findByPedidoId(Long pedidoId);

    Optional<PedidoReembolso> findByOnvoReembolsoId(String onvoReembolsoId);

    List<PedidoReembolso> findByPagoId(Long pagoId);

    /**
     * Guarda el id del refund de ONVO apenas responde el POST, solo en la fila de ESE POST (en vuelo, misma clave de
     * idempotencia y sin id todavía). Devuelve las filas actualizadas (0 o 1).
     */
    @Modifying
    @Query("UPDATE PedidoReembolso f SET f.onvoReembolsoId = :refundId WHERE f.pedidoId = :pedidoId "
        + "AND f.idempotencyKey = :key AND f.onvoReembolsoId IS NULL AND f.estado = 'EN_VUELO'")
    int guardarIdDelRefund(@Param("pedidoId") Long pedidoId, @Param("key") String key, @Param("refundId") String refundId);
}
