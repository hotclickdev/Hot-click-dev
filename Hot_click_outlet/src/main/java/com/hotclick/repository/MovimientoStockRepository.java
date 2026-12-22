package com.hotclick.repository;

import com.hotclick.model.MovimientoStock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MovimientoStockRepository extends JpaRepository<MovimientoStock, Long> {

    List<MovimientoStock> findByProductoIdOrderByFechaMovimientoDesc(Long productoId);

    Page<MovimientoStock> findByProductoIdOrderByFechaMovimientoDesc(Long productoId, Pageable pageable);

    List<MovimientoStock> findByTipoMovimientoOrderByFechaMovimientoDesc(String tipoMovimiento);

    /** ¿Ya hay un movimiento de este tipo con esta referencia? (p. ej. DEVOLUCION de un pedido). */
    boolean existsByTipoMovimientoAndReferenciaTipoAndReferenciaId(String tipoMovimiento, String referenciaTipo, Long referenciaId);

    /** Unidades movidas por producto para una referencia (p. ej. lo que la VENTA de un pedido descontó de verdad). */
    @Query("SELECT m.producto.id AS productoId, SUM(m.cantidad) AS cantidad FROM MovimientoStock m "
         + "WHERE m.tipoMovimiento = :tipo AND m.referenciaTipo = :referenciaTipo AND m.referenciaId = :referenciaId "
         + "GROUP BY m.producto.id")
    List<CantidadPorProducto> sumarPorProducto(@Param("tipo") String tipo, @Param("referenciaTipo") String referenciaTipo,
                                               @Param("referenciaId") Long referenciaId);

    interface CantidadPorProducto {
        Long getProductoId();
        Long getCantidad();
    }
}
