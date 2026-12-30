package com.hotclick.repository;

import com.hotclick.model.ComprobanteSinpe;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ComprobanteSinpeRepository extends JpaRepository<ComprobanteSinpe, Long> {

    Optional<ComprobanteSinpe> findByPedidoId(Long pedidoId);

    /** P-02: SELECT ... FOR UPDATE; aprobar y rechazar se serializan sobre la fila del comprobante. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ComprobanteSinpe c WHERE c.id = :id")
    Optional<ComprobanteSinpe> findByIdForUpdate(@Param("id") Long id);

    // Las dos búsquedas paginadas traen el pedido: el controller arma ComprobanteSinpeDTO (lee numeroPedido y
    // total) cuando la transacción de listar ya cerró, y con pedido LAZY eso daba 500 en cuanto había filas.
    @EntityGraph(attributePaths = "pedido")
    @Query("SELECT c FROM ComprobanteSinpe c WHERE (:estado IS NULL OR c.estado = :estado) ORDER BY c.fechaSubida DESC")
    Page<ComprobanteSinpe> buscarPorEstado(@Param("estado") String estado, Pageable pageable);

    @EntityGraph(attributePaths = "pedido")
    @Query("SELECT c FROM ComprobanteSinpe c WHERE (:estado IS NULL OR c.estado = :estado) "
            + "AND c.pedido.empresa.id = :empresaId ORDER BY c.fechaSubida DESC")
    Page<ComprobanteSinpe> buscarPorEstadoYEmpresa(@Param("estado") String estado,
                                                   @Param("empresaId") Long empresaId,
                                                   Pageable pageable);

    long countByEstado(String estado);

    @Query("SELECT c FROM ComprobanteSinpe c WHERE c.estado = 'PENDIENTE' AND c.fechaSubida < :corte")
    List<ComprobanteSinpe> findPendientesExpirados(@Param("corte") LocalDateTime corte);

    /** Scheduler-safe: filtra por empresa para aislamiento en multi-tenant. */
    @Query("SELECT c FROM ComprobanteSinpe c WHERE c.estado = 'PENDIENTE' AND c.fechaSubida < :corte AND c.pedido.empresa.id = :empresaId")
    List<ComprobanteSinpe> findPendientesExpiradosByEmpresa(@Param("corte") LocalDateTime corte, @Param("empresaId") Long empresaId);
}
