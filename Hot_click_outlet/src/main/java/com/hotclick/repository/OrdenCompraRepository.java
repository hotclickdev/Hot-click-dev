package com.hotclick.repository;

import com.hotclick.model.OrdenCompra;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface OrdenCompraRepository extends JpaRepository<OrdenCompra, Long> {

    // No se hace fetch de u.roles junto con o.items: Hibernate no permite traer
    // dos colecciones tipo bag (List) en la misma consulta → MultipleBagFetchException.
    // La usuario se trae por su id/nombre; sus roles no se necesitan para la orden.
    @Query("SELECT o FROM OrdenCompra o LEFT JOIN FETCH o.items i LEFT JOIN FETCH i.producto " +
           "LEFT JOIN FETCH o.proveedor LEFT JOIN FETCH o.usuario u " +
           "WHERE o.empresa.id = :empresaId ORDER BY o.fechaOrden DESC")
    List<OrdenCompra> findByEmpresaIdConDetalles(@Param("empresaId") Long empresaId);

    @Query("SELECT o FROM OrdenCompra o LEFT JOIN FETCH o.items i LEFT JOIN FETCH i.producto " +
           "LEFT JOIN FETCH o.proveedor LEFT JOIN FETCH o.usuario u WHERE o.id = :id")
    Optional<OrdenCompra> findByIdConDetalles(@Param("id") Long id);

    /**
     * Historial de precios pagados a un proveedor — para la pestaña de costos en su ficha. Solo las órdenes del
     * negocio dueño del proveedor (uno sin negocio lo ve únicamente el ADMIN, con todas sus órdenes).
     */
    @Query("SELECT o FROM OrdenCompra o LEFT JOIN FETCH o.items i LEFT JOIN FETCH i.producto " +
           "WHERE o.proveedor.id = :proveedorId " +
           "AND (o.proveedor.empresa IS NULL OR o.empresa = o.proveedor.empresa) ORDER BY o.fechaOrden DESC")
    List<OrdenCompra> findByProveedorIdConDetalles(@Param("proveedorId") Long proveedorId);

    /** Total de compras a proveedor RECIBIDAS en el período — para contraste de COGS en reportes. */
    @Query(value =
        "SELECT COALESCE(SUM(oc.total), 0) " +
        "FROM hot_click_orden_compra_tb oc " +
        "WHERE oc.fk_id_empresa = :empresaId " +
        "AND oc.estado = 'RECIBIDA' " +
        "AND (:desde IS NULL OR CAST(oc.fecha_recepcion AS date) >= CAST(:desde AS date)) " +
        "AND (:hasta IS NULL OR CAST(oc.fecha_recepcion AS date) <= CAST(:hasta AS date))",
        nativeQuery = true)
    long sumComprasRecibidasEnPeriodo(@Param("empresaId") Long empresaId,
                                      @Param("desde") String desde,
                                      @Param("hasta") String hasta);
}
