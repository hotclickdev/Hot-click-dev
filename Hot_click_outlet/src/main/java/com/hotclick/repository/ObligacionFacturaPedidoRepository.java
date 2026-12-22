package com.hotclick.repository;

import com.hotclick.model.ObligacionFacturaPedido;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ObligacionFacturaPedidoRepository extends JpaRepository<ObligacionFacturaPedido, Long> {
    Optional<ObligacionFacturaPedido> findByPedidoId(Long pedidoId);

    /**
     * Alta atómica de la solicitud: 1 si la creó, 0 si el pedido ya tenía una ({@code uq_obligacion_factura_pedido}).
     * Con solicitudes simultáneas PostgreSQL espera a la primera y no aborta la transacción, así que la segunda puede
     * leer la fila existente (con {@code saveAndFlush} la sesión quedaba inservible y respondía 500).
     */
    @Modifying
    @Query(value = """
        INSERT INTO hot_click_obligacion_factura_tb
            (fk_id_pedido, fk_id_empresa, estado, modalidad, receptor_cedula, receptor_nombre, receptor_correo,
             solicitada_en, fecha_limite, enlace_intentos, contactado, version, creado_en, actualizado_en)
        VALUES
            (:#{#o.pedidoId}, :#{#o.empresaId}, :#{#o.estado}, :#{#o.modalidad}, :#{#o.receptorCedula},
             :#{#o.receptorNombre}, :#{#o.receptorCorreo}, :#{#o.solicitadaEn}, :#{#o.fechaLimite},
             0, FALSE, 0, :#{#o.creadoEn}, :#{#o.actualizadoEn})
        ON CONFLICT DO NOTHING
        """, nativeQuery = true)
    int insertarSiNoExiste(@Param("o") ObligacionFacturaPedido o);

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
