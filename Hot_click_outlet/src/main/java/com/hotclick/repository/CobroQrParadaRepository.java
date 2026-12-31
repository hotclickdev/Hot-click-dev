package com.hotclick.repository;

import com.hotclick.model.CobroQrParada;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** M-QR (V278): cobros por QR de ONVO en paradas de rutas de reparto. */
@Repository
public interface CobroQrParadaRepository extends JpaRepository<CobroQrParada, Long> {

    Optional<CobroQrParada> findFirstByPedidoIdAndEstado(Long pedidoId, String estado);

    boolean existsByPedidoIdAndEstado(Long pedidoId, String estado);

    Optional<CobroQrParada> findFirstByPedidoIdOrderByCreadoEnDesc(Long pedidoId);

    Optional<CobroQrParada> findByOnvoSessionId(String onvoSessionId);

    List<CobroQrParada> findByPedidoIdInAndEstadoIn(Collection<Long> pedidoIds, Collection<String> estados);

    List<CobroQrParada> findByEstadoOrderByCreadoEnAsc(String estado, Pageable pageable);

    /** Bloquea el cobro hasta el commit. Orden: primero el pedido y después el cobro (ver CobroQrParadaEscritor). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM CobroQrParada c WHERE c.id = :id")
    Optional<CobroQrParada> findByIdForUpdate(@Param("id") Long id);
}
