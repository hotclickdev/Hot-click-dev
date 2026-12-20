package com.hotclick.repository;

import com.hotclick.model.PedidoReembolso;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PedidoReembolsoRepository extends JpaRepository<PedidoReembolso, Long> {

    Optional<PedidoReembolso> findByPedidoId(Long pedidoId);

    Optional<PedidoReembolso> findByOnvoReembolsoId(String onvoReembolsoId);

    List<PedidoReembolso> findByPagoId(Long pagoId);
}
