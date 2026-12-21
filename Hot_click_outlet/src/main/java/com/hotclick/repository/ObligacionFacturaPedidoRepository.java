package com.hotclick.repository;

import com.hotclick.model.ObligacionFacturaPedido;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ObligacionFacturaPedidoRepository extends JpaRepository<ObligacionFacturaPedido, Long> {
    Optional<ObligacionFacturaPedido> findByPedidoId(Long pedidoId);
    Optional<ObligacionFacturaPedido> findByIdAndEmpresaId(Long id, Long empresaId);
    List<ObligacionFacturaPedido> findByEstadoOrderBySolicitadaEnAsc(String estado, Pageable pageable);
    List<ObligacionFacturaPedido> findByEmpresaIdOrderBySolicitadaEnDesc(Long empresaId, Pageable pageable);
    List<ObligacionFacturaPedido> findByEmpresaIdAndEstadoIn(Long empresaId, Collection<String> estados);
    List<ObligacionFacturaPedido> findByEnlacePagoId(Long enlacePagoId);
    List<ObligacionFacturaPedido> findByEstadoInOrderByActualizadoEnDesc(Collection<String> estados, Pageable pageable);
    long countByEstado(String estado);

    @Query("SELECT o.estado, COUNT(o) FROM ObligacionFacturaPedido o GROUP BY o.estado")
    List<Object[]> contarPorEstado();
    boolean existsByClaveXmlAndIdNot(String claveXml, Long id);
    List<ObligacionFacturaPedido> findByEnlacesPreviosContaining(String fragmento);

    @Query("SELECT COALESCE(SUM(o.recargoCrc),0) FROM ObligacionFacturaPedido o WHERE o.estado IN :estados")
    long sumarRecargo(@Param("estados") Collection<String> estados);

    @Query("SELECT COALESCE(SUM(o.recargoCrc),0) FROM ObligacionFacturaPedido o "
        + "WHERE o.estado = 'RECARGO_PAGADO' AND o.recargoPagadoEn >= :desde AND o.recargoPagadoEn < :hasta")
    long sumarPagadoEntre(@Param("desde") LocalDateTime desde, @Param("hasta") LocalDateTime hasta);

    @Query("SELECT DISTINCT o.empresaId FROM ObligacionFacturaPedido o WHERE o.estado IN :estados")
    List<Long> empresasConEstado(@Param("estados") Collection<String> estados);
}
