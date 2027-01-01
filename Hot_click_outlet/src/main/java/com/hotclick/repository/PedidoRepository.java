package com.hotclick.repository;

import com.hotclick.model.Pedido;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PedidoRepository extends JpaRepository<Pedido, Long> {

    /** Estados de un pedido cobrado, para JPQL. Debe coincidir con CrmAdminService.ESTADOS_PAGADOS. */
    String ESTADOS_COBRADOS_JPQL = "('PAGADO', 'CONFIRMADO', 'PREPARANDO', 'EN_PREPARACION', 'ENVIADO', 'LISTO_RETIRO', 'ENTREGADO', 'COMPLETADO')";

    /** A3: bloquea la venta (SELECT ... FOR UPDATE) antes de anularla/devolverla: evita la doble anulación. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Pedido p WHERE p.id = :id")
    Optional<Pedido> findByIdForUpdate(@Param("id") Long id);


    Optional<Pedido> findByNumeroPedido(String numeroPedido);

    /**
     * G10: pedidos de envío propio entregados entre {@code desde} y {@code hasta} (fecha de entrega real) que el comprador
     * todavía no confirmó. Excluye pedidos de prueba y eliminados. Trae comprador y empresa para armar el correo.
     */
    @Query("SELECT p FROM Pedido p LEFT JOIN FETCH p.usuarioFinal LEFT JOIN FETCH p.empresa "
         + "WHERE p.metodoEnvio = 'ENVIO_PROPIO_NEGOCIO' AND p.estadoPedido IN ('ENTREGADO', 'COMPLETADO') "
         + "AND p.recibidoConfirmadoEn IS NULL AND p.esPrueba = false "
         + "AND p.fechaEntregaReal BETWEEN :desde AND :hasta "
         + "AND (p.estado IS NULL OR p.estado <> 3)")
    List<Pedido> findEnvioPropioSinConfirmar(@Param("desde") java.time.LocalDate desde, @Param("hasta") java.time.LocalDate hasta);

    /**
     * Cierre automático por rastreo: pedidos por Correos (Envío Normal o DOMICILIO de la tienda pública) en ENVIADO con
     * guía y rastreo de Correos (sin URL propia o de correos.go.cr), despachados desde {@code desde} o sin fecha de
     * envío. Excluye eliminados. Solo trae lo necesario para consultar la guía.
     */
    @Query("SELECT new com.hotclick.service.envio.correos.CandidatoCierreCorreos(p.id, p.numeroGuia, p.fechaEnvio) "
         + "FROM Pedido p WHERE p.estadoPedido = 'ENVIADO' "
         + "AND p.numeroGuia IS NOT NULL AND TRIM(p.numeroGuia) <> '' "
         + "AND (UPPER(p.metodoEnvio) LIKE 'ENVIO_NORMAL%' OR UPPER(p.metodoEnvio) = 'DOMICILIO') "
         + "AND (p.urlTracking IS NULL OR p.urlTracking LIKE '%correos.go.cr%') "
         + "AND (p.fechaEnvio IS NULL OR p.fechaEnvio >= :desde) "
         + "AND (p.estado IS NULL OR p.estado <> 3) ORDER BY p.id")
    List<com.hotclick.service.envio.correos.CandidatoCierreCorreos> candidatosCierreAutoCorreos(
        @Param("desde") java.time.LocalDateTime desde, Pageable pagina);

    /**
     * Reclama el paquete para confirmar su pago: devuelve 1 solo a la primera confirmación
     * (webhook o retorno de ONVO, cleanup, admin o SINPE); las demás esperan el lock de fila y ven 0.
     */
    @Modifying
    @Query("UPDATE Pedido p SET p.estadoPedido = 'PAGADO' WHERE p.id = :id AND p.estadoPedido NOT IN :yaConfirmados")
    int reclamarParaConfirmar(@Param("id") Long id, @Param("yaConfirmados") Collection<String> yaConfirmados);

    /** Estado actual en la base (no el de la copia en memoria) de los paquetes dados. */
    @Query("SELECT p.estadoPedido FROM Pedido p WHERE p.id IN :ids")
    List<String> estadosDe(@Param("ids") Collection<Long> ids);

    /**
     * Paquetes cancelados en paralelo a un cobro parcial del grupo: pasan a REVISION_SOBREVENTA (no se
     * despachan; un ADMIN los resuelve) solo si siguen CANCELADO. Devuelve cuántos se marcaron.
     */
    @Modifying
    @Query("UPDATE Pedido p SET p.estadoPedido = 'REVISION_SOBREVENTA' WHERE p.id IN :ids AND p.estadoPedido = 'CANCELADO'")
    int marcarRevisionSiCancelado(@Param("ids") Collection<Long> ids);

    List<Pedido> findByGrupoPagoOrderByIdAsc(String grupoPago);

    /**
     * fix2 (locks entre procesos): bloquea TODOS los pedidos del grupo con {@code SELECT ... FOR UPDATE ORDER BY id}
     * (mismo orden en todas las transacciones). Si alguno ya estaba en la sesión, quien llama debe releerlo con
     * {@code refresh} después del lock (la consulta devuelve la copia de la sesión, no la fila actual).
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Pedido p WHERE p.grupoPago = :grupo ORDER BY p.id")
    List<Pedido> findByGrupoPagoForUpdateOrderById(@Param("grupo") String grupo);

    /**
     * fix2: bloquea pedidos concretos con {@code SELECT ... WHERE id IN ... ORDER BY id FOR UPDATE} (mismo orden en
     * todas las transacciones). Quien llama relee (refresh) las copias que ya estuvieran en la sesión.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Pedido p WHERE p.id IN :ids ORDER BY p.id")
    List<Pedido> findAllByIdForUpdateOrderById(@Param("ids") Collection<Long> ids);

    List<Pedido> findByCompra_IdOrderByNumeroPaqueteAsc(Long compraId);

    /** Paquetes de una compra con empresa, comprador y bodega; los items van con {@link #cargarItemsDe}. */
    @Query("SELECT DISTINCT p FROM Pedido p " +
           "LEFT JOIN FETCH p.empresa " +
           "LEFT JOIN FETCH p.usuarioFinal " +
           "LEFT JOIN FETCH p.bodega " +
           "LEFT JOIN FETCH p.compra " +
           "WHERE p.compra.id = :compraId ORDER BY p.numeroPaquete ASC")
    List<Pedido> findPaquetesDeCompra(@Param("compraId") Long compraId);

    @Query("SELECT DISTINCT p FROM Pedido p LEFT JOIN FETCH p.items i LEFT JOIN FETCH i.producto WHERE p.id IN :ids")
    List<Pedido> cargarItemsDe(@Param("ids") Collection<Long> ids);

    /** Cambia el estado de todos los paquetes de un checkout (mismo grupo de pago) en un solo UPDATE. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Pedido p SET p.estadoPedido = :estado WHERE p.grupoPago = :grupoPago")
    int actualizarEstadoPorGrupoPago(@Param("grupoPago") String grupoPago, @Param("estado") String estado);

    /** Enlace público de seguimiento — token aleatorio de 64 hex, nunca el id numérico. */
    Optional<Pedido> findByTokenSeguimiento(String tokenSeguimiento);

    /** Detalle completo — evita LazyInitializationException al serializar empresa/usuarioFinal/bodega/items. */
    @Query("SELECT DISTINCT p FROM Pedido p " +
           "LEFT JOIN FETCH p.empresa " +
           "LEFT JOIN FETCH p.usuarioFinal " +
           "LEFT JOIN FETCH p.bodega " +
           "LEFT JOIN FETCH p.items " +
           "LEFT JOIN FETCH p.compra " +
           "WHERE p.id = :id")
    Optional<Pedido> findByIdWithDetails(@Param("id") Long id);

    /** F29 CRM tenant check — verifica si un cliente tiene pedidos en una empresa específica. */
    @Query("SELECT CASE WHEN COUNT(p) > 0 THEN true ELSE false END FROM Pedido p WHERE p.usuarioFinal.id = :usuarioFinalId AND p.empresa.id = :empresaId AND (p.origen IS NULL OR p.origen <> 'ONLINE' OR p.clienteNombre IS NULL OR (p.usuarioFinal.identificacion LIKE 'GUEST-%' AND p.usuarioFinal.clerkUserId IS NULL))")
    boolean existsByUsuarioFinalIdAndEmpresaId(@Param("usuarioFinalId") Long usuarioFinalId, @Param("empresaId") Long empresaId);

    @Query("SELECT p.clienteTel FROM Pedido p WHERE p.usuarioFinal.id = :usuarioId AND p.empresa.id = :empresaId "
        + "AND p.clienteTel IS NOT NULL ORDER BY p.fechaPedido DESC")
    List<String> telefonosEscritos(@Param("usuarioId") Long usuarioId, @Param("empresaId") Long empresaId,
                                   org.springframework.data.domain.Pageable pageable);

    /**
     * Teléfono de un cliente que puede ver el negocio. La cuenta de invitado es una sola por correo y la comparten
     * los negocios, así que cada uno ve el escrito en sus propios pedidos. Sin negocio (ADMIN), el de la cuenta.
     */
    default String telefonoClienteVisible(com.hotclick.model.Usuario u, Long empresaId) {
        if (empresaId == null || u.getClerkUserId() != null
                || u.getIdentificacion() == null || !u.getIdentificacion().startsWith("GUEST-")) {
            return u.getTelefono();
        }
        return telefonosEscritos(u.getId(), empresaId, org.springframework.data.domain.PageRequest.of(0, 1))
            .stream().findFirst().orElse(null);
    }

    Page<Pedido> findByUsuarioFinalIdOrderByFechaPedidoDesc(Long usuarioId, Pageable pageable);

    @Query(value = "SELECT p FROM Pedido p " +
                   "LEFT JOIN FETCH p.usuarioFinal " +
                   "LEFT JOIN FETCH p.bodega " +
                   "LEFT JOIN FETCH p.empresa " +
                   "LEFT JOIN FETCH p.compra " +
                   "WHERE p.usuarioFinal.id = :usuarioId " +
                   "ORDER BY p.fechaPedido DESC, p.id ASC",
           countQuery = "SELECT COUNT(p) FROM Pedido p WHERE p.usuarioFinal.id = :usuarioId")
    Page<Pedido> findPaginaDelComprador(@Param("usuarioId") Long usuarioId, Pageable pageable);

    /** Con items precargados — evita N+1 al iterar items en listarPorUsuario. */
    @Query("SELECT DISTINCT p FROM Pedido p LEFT JOIN FETCH p.items WHERE p.usuarioFinal.id = :usuarioId ORDER BY p.fechaPedido DESC")
    List<Pedido> findByUsuarioFinalIdWithItems(@Param("usuarioId") Long usuarioId);

    /** Variante batch de findByUsuarioFinalIdWithItems — una sola consulta para N clientes (evita N+1 en métricas LTV). */
    @Query("SELECT DISTINCT p FROM Pedido p LEFT JOIN FETCH p.items WHERE p.usuarioFinal.id IN :ids ORDER BY p.fechaPedido DESC")
    List<Pedido> findByUsuarioFinalIdInWithItems(@Param("ids") Collection<Long> ids);

    /** Con items + usuarioFinal + bodega precargados — evita N+1 y LazyInitializationException al serializar en listarPendientes por empresa. */
    @Query("SELECT DISTINCT p FROM Pedido p LEFT JOIN FETCH p.items LEFT JOIN FETCH p.usuarioFinal LEFT JOIN FETCH p.bodega WHERE p.empresa.id = :empresaId AND p.estadoPedido = :estadoPedido AND p.estado = :estado")
    List<Pedido> findByEmpresaIdAndEstadoPedidoWithItems(@Param("empresaId") Long empresaId, @Param("estadoPedido") String estadoPedido, @Param("estado") Integer estado);

    /** Con items + usuarioFinal + bodega precargados — variante ADMIN (todas las empresas) de findByEmpresaIdAndEstadoPedidoWithItems. */
    @Query("SELECT DISTINCT p FROM Pedido p LEFT JOIN FETCH p.items LEFT JOIN FETCH p.usuarioFinal LEFT JOIN FETCH p.bodega WHERE p.estadoPedido = :estadoPedido AND p.estado = :estado")
    List<Pedido> findByEstadoPedidoAndEstado(@Param("estadoPedido") String estadoPedido, @Param("estado") Integer estado);

    // P-04: las métricas excluyen pedidos cobrados con llave de prueba (es_prueba).
    @Query("SELECT COUNT(p) FROM Pedido p WHERE p.estadoPedido = :estadoPedido AND p.estado = :estado AND p.esPrueba = false")
    Long countByEstadoPedidoAndEstado(@Param("estadoPedido") String estadoPedido, @Param("estado") Integer estado);

    @Query("SELECT COUNT(p) FROM Pedido p WHERE p.esPrueba = false")
    long countTotalPedidos();

    /** Total de ventas del panel: solo pedidos cobrados (mismos estados que CrmAdminService.ESTADOS_PAGADOS). */
    @Query("SELECT COALESCE(SUM(p.totalPedido), 0) FROM Pedido p WHERE p.esPrueba = false AND p.estadoPedido IN " + ESTADOS_COBRADOS_JPQL)
    long sumTotalVentas();

    @Query("SELECT DISTINCT p FROM Pedido p " +
           "LEFT JOIN FETCH p.usuarioFinal " +
           "LEFT JOIN FETCH p.items i " +
           "LEFT JOIN FETCH i.producto pr " +
           "LEFT JOIN FETCH pr.categoria " +
           "ORDER BY p.fechaPedido DESC")
    List<Pedido> findAllWithDetails();

    /** Paginated header-only — para AdminReportes (sin items, evita in-memory full table scan) */
    Page<Pedido> findAllByOrderByFechaPedidoDesc(Pageable pageable);

    /** Ídem pero filtrado por empresa — para EMPRENDEDOR */
    @Query("SELECT p FROM Pedido p WHERE p.empresa.id = :empresaId ORDER BY p.fechaPedido DESC")
    Page<Pedido> findByEmpresaIdOrderByFechaPedidoDesc(@Param("empresaId") Long empresaId, Pageable pageable);

    @Query("SELECT DISTINCT p FROM Pedido p " +
           "LEFT JOIN FETCH p.usuarioFinal " +
           "LEFT JOIN FETCH p.items i " +
           "LEFT JOIN FETCH i.producto pr " +
           "LEFT JOIN FETCH pr.categoria " +
           "WHERE p.empresa.id = :empresaId " +
           "ORDER BY p.fechaPedido DESC")
    List<Pedido> findAllWithDetailsByEmpresaId(@Param("empresaId") Long empresaId);

    /** Paginación en dos pasos (sin fetch de colecciones en la página): ids del negocio, más recientes primero. */
    @Query(value = "SELECT p.id FROM Pedido p WHERE p.empresa.id = :empresaId ORDER BY p.fechaPedido DESC, p.id DESC",
           countQuery = "SELECT COUNT(p) FROM Pedido p WHERE p.empresa.id = :empresaId")
    Page<Long> findIdsByEmpresaIdRecientes(@Param("empresaId") Long empresaId, Pageable pageable);

    /** Ídem, todas las empresas (solo ADMIN de plataforma sin impersonar). */
    @Query(value = "SELECT p.id FROM Pedido p ORDER BY p.fechaPedido DESC, p.id DESC",
           countQuery = "SELECT COUNT(p) FROM Pedido p")
    Page<Long> findIdsRecientes(Pageable pageable);

    /** Segundo paso: pedidos con cliente, items, producto y categoría en una sola consulta (sin N+1). */
    @Query("SELECT DISTINCT p FROM Pedido p " +
           "LEFT JOIN FETCH p.usuarioFinal " +
           "LEFT JOIN FETCH p.items i " +
           "LEFT JOIN FETCH i.producto pr " +
           "LEFT JOIN FETCH pr.categoria " +
           "WHERE p.id IN :ids")
    List<Pedido> findAllWithDetailsByIdIn(@Param("ids") java.util.Collection<Long> ids);

    @Query("SELECT p FROM Pedido p WHERE p.empresa.id = :empresaId AND p.estadoPedido = :estadoPedido AND p.estado = :estado")
    List<Pedido> findByEmpresaIdAndEstadoPedidoAndEstado(@Param("empresaId") Long empresaId, @Param("estadoPedido") String estadoPedido, @Param("estado") Integer estado);

    /** F30 — COUNT sin cargar entidades (reemplaza .size() en DashboardService). */
    @Query("SELECT COUNT(p) FROM Pedido p WHERE p.empresa.id = :empresaId AND p.estadoPedido = :estadoPedido AND p.estado = :estado AND p.esPrueba = false")
    long countByEmpresaIdAndEstadoPedidoAndEstado(@Param("empresaId") Long empresaId, @Param("estadoPedido") String estadoPedido, @Param("estado") Integer estado);

    @Query("SELECT COUNT(p) FROM Pedido p WHERE p.empresa.id = :empresaId AND p.esPrueba = false")
    long countTotalPedidosByEmpresaId(@Param("empresaId") Long empresaId);

    @Query("SELECT COALESCE(SUM(p.totalPedido), 0) FROM Pedido p WHERE p.empresa.id = :empresaId AND p.esPrueba = false AND p.estadoPedido IN " + ESTADOS_COBRADOS_JPQL)
    long sumTotalVentasByEmpresaId(@Param("empresaId") Long empresaId);

    @Query("SELECT DISTINCT p FROM Pedido p " +
           "LEFT JOIN FETCH p.usuarioFinal " +
           "LEFT JOIN FETCH p.items i " +
           "LEFT JOIN FETCH i.producto pr " +
           "WHERE p.empresa.id = :empresaId " +
           "ORDER BY p.fechaPedido DESC")
    List<Pedido> findUltimosByEmpresaId(@Param("empresaId") Long empresaId, Pageable pageable);

    @Query("SELECT DISTINCT p FROM Pedido p " +
           "LEFT JOIN FETCH p.items i " +
           "LEFT JOIN FETCH i.producto pr " +
           "WHERE p.usuarioFinal.id = :usuarioId AND p.estadoPedido = 'ENTREGADO' " +
           // Seguridad #343: compras externas registradas a mano no habilitan reseñas.
           "AND NOT (UPPER(COALESCE(p.origen, '')) = 'MANUAL' AND UPPER(TRIM(COALESCE(p.metodoPago, ''))) = 'EXTERNO')")
    List<Pedido> findEntregadosConItemsByUsuarioId(@Param("usuarioId") Long usuarioId);

    @Query("SELECT DISTINCT p FROM Pedido p " +
           "LEFT JOIN FETCH p.items i " +
           "LEFT JOIN FETCH i.producto pr " +
           "LEFT JOIN FETCH p.usuarioFinal " +
           "WHERE p.empresa.id = :empresaId AND p.estadoPedido = 'ENTREGADO'")
    List<Pedido> findEntregadosConItemsByEmpresaId(@Param("empresaId") Long empresaId);

    @Query("SELECT DISTINCT p FROM Pedido p LEFT JOIN FETCH p.items i LEFT JOIN FETCH i.producto LEFT JOIN FETCH p.usuarioFinal " +
           "WHERE p.empresa.id = :empresaId AND p.origen = :origen " +
           "ORDER BY p.fechaPedido DESC")
    List<Pedido> findByEmpresaIdAndOrigenOrderByFechaPedidoDesc(
            @Param("empresaId") Long empresaId, @Param("origen") String origen);

    @Query(value = "SELECT COUNT(p.id_pedido), COALESCE(SUM(p.total_pedido), 0) " +
                   "FROM hot_click_pedido_tb p " +
                   "WHERE p.fk_id_usuario_final = :userId " +
                   "AND p.estado_pedido IN ('ENTREGADO','COMPLETADO') AND p.es_prueba = false",
           nativeQuery = true)
    List<Object[]> statsPorUsuario(@Param("userId") Long userId);

    /** P8-01: mismas estadísticas pero solo con pedidos de un negocio. */
    @Query(value = "SELECT COUNT(p.id_pedido), COALESCE(SUM(p.total_pedido), 0) " +
                   "FROM hot_click_pedido_tb p " +
                   "WHERE p.fk_id_usuario_final = :userId AND p.fk_id_empresa = :empresaId " +
                   "AND p.estado_pedido IN ('ENTREGADO','COMPLETADO') AND p.es_prueba = false",
           nativeQuery = true)
    List<Object[]> statsPorUsuarioYEmpresa(@Param("userId") Long userId, @Param("empresaId") Long empresaId);

    /** P8-01: historial del cliente solo en un negocio. */
    @Query("SELECT p FROM Pedido p WHERE p.usuarioFinal.id = :usuarioId AND p.empresa.id = :empresaId ORDER BY p.fechaPedido DESC")
    Page<Pedido> findByUsuarioFinalIdAndEmpresaIdOrderByFechaPedidoDesc(@Param("usuarioId") Long usuarioId,
            @Param("empresaId") Long empresaId, Pageable pageable);

    /**
     * Reporte IVA — agregados financieros del período (ventas POS + e-commerce).
     * Orden de columnas: cantidadVentas, ventasTotales, subtotal, costoEnvio, cmv,
     * utilidadBruta, ivaConfirmado, ivaEstimado.
     */
    @Query(value =
        "SELECT COUNT(p.id_pedido), " +
        "COALESCE(SUM(p.total_pedido), 0), " +
        "COALESCE(SUM(p.subtotal), 0), " +
        "COALESCE(SUM(p.costo_envio), 0), " +
        "COALESCE(SUM(p.costo_total_productos), 0), " +
        "COALESCE(SUM(p.utilidad_bruta), 0), " +
        "COALESCE(SUM(CASE WHEN p.aplica_impuesto = true THEN p.monto_impuesto ELSE 0 END), 0), " +
        "COALESCE(SUM(ROUND(p.subtotal * 13.0 / 113.0)), 0) " +
        "FROM hot_click_pedido_tb p " +
        "WHERE p.fk_id_empresa = :empresaId " +
        "AND p.estado_pedido IN ('ENTREGADO','COMPLETADO') AND p.es_prueba = false " +
        "AND (:desde IS NULL OR CAST(p.fecha_pedido AS date) >= CAST(:desde AS date)) " +
        "AND (:hasta IS NULL OR CAST(p.fecha_pedido AS date) <= CAST(:hasta AS date))",
        nativeQuery = true)
    List<Object[]> reporteIvaKpis(@Param("empresaId") Long empresaId,
                                 @Param("desde") String desde,
                                 @Param("hasta") String hasta);

    /**
     * Reporte IVA — detalle fila por fila para exportación a CSV (control contable).
     * Orden de columnas: fecha, documento, cliente, subtotal, iva, total, metodoPago, origen.
     */
    @Query(value =
        "SELECT CAST(p.fecha_pedido AS date), " +
        "p.numero_pedido, " +
        "COALESCE(NULLIF(p.cliente_nombre, ''), u.nombre, 'Consumidor Final'), " +
        "p.subtotal, " +
        "CASE WHEN p.aplica_impuesto = true THEN p.monto_impuesto ELSE ROUND(p.subtotal * 13.0 / 113.0) END, " +
        "p.total_pedido, " +
        "COALESCE(p.metodo_pago, '-'), " +
        "COALESCE(p.origen, 'ONLINE') " +
        "FROM hot_click_pedido_tb p " +
        "LEFT JOIN hot_click_usuario_tb u ON u.id_usuario = p.fk_id_usuario_final " +
        "WHERE p.fk_id_empresa = :empresaId " +
        "AND p.estado_pedido IN ('ENTREGADO','COMPLETADO') AND p.es_prueba = false " +
        "AND (:desde IS NULL OR CAST(p.fecha_pedido AS date) >= CAST(:desde AS date)) " +
        "AND (:hasta IS NULL OR CAST(p.fecha_pedido AS date) <= CAST(:hasta AS date)) " +
        "ORDER BY p.fecha_pedido DESC",
        nativeQuery = true)
    List<Object[]> reporteIvaDetalle(@Param("empresaId") Long empresaId,
                                     @Param("desde") String desde,
                                     @Param("hasta") String hasta);
    @Query("""
        SELECT COUNT(p) FROM Pedido p
        WHERE p.fechaPedido >= :desde AND p.fechaPedido < :hasta
          AND p.estadoPedido IN :estados
          AND p.esPrueba = false
        """)
    long countPorEstadosEnPeriodo(
        @Param("desde") java.time.LocalDateTime desde,
        @Param("hasta") java.time.LocalDateTime hasta,
        @Param("estados") Collection<String> estados);

    @Query("""
        SELECT COALESCE(SUM(p.totalPedido), 0) FROM Pedido p
        WHERE p.fechaPedido >= :desde AND p.fechaPedido < :hasta
          AND p.estadoPedido IN :estados
          AND (:empresaId IS NULL OR p.empresa.id = :empresaId)
          AND p.esPrueba = false
        """)
    long sumTotalEnPeriodo(
        @Param("empresaId") Long empresaId,
        @Param("desde") java.time.LocalDateTime desde,
        @Param("hasta") java.time.LocalDateTime hasta,
        @Param("estados") java.util.Collection<String> estados);

    @Query("""
        SELECT DISTINCT p FROM Pedido p
        JOIN FETCH p.empresa
        WHERE p.fechaPedido >= :desde AND p.fechaPedido < :hasta
          AND p.estadoPedido IN :estados
          AND p.esPrueba = false
        """)
    List<Pedido> findConEmpresaEnPeriodo(
        @Param("desde") java.time.LocalDateTime desde,
        @Param("hasta") java.time.LocalDateTime hasta,
        @Param("estados") Collection<String> estados);

    @Query("""
        SELECT p FROM Pedido p
        JOIN FETCH p.empresa
        WHERE p.estadoPedido = 'PAGADO' AND p.fechaEnvio IS NULL AND p.fechaPedido < :limite
          AND p.esPrueba = false
        """)
    List<Pedido> findPagadosSinMovimiento(@Param("limite") java.time.LocalDateTime limite);

    /** Ficha de empresa: pedidos sin movimiento de una sola empresa, ya sin pedidos de prueba. */
    @Query("""
        SELECT p FROM Pedido p
        WHERE p.empresa.id = :empresaId
          AND p.estadoPedido = 'PAGADO' AND p.fechaEnvio IS NULL AND p.fechaPedido < :limite
          AND p.esPrueba = false
        """)
    List<Pedido> findPagadosSinMovimientoPorEmpresa(
        @Param("empresaId") Long empresaId, @Param("limite") java.time.LocalDateTime limite);

    @Query("""
        SELECT DISTINCT p FROM Pedido p
        LEFT JOIN FETCH p.items i
        LEFT JOIN FETCH i.producto
        LEFT JOIN FETCH p.usuarioFinal
        LEFT JOIN FETCH p.empresa
        WHERE p.id = :id
        """)
    java.util.Optional<Pedido> findParaConsola(@Param("id") Long id);

    @Query("""
        SELECT p FROM Pedido p
        LEFT JOIN FETCH p.empresa
        WHERE p.usuarioFinal.id = :usuarioId
        ORDER BY p.fechaPedido DESC
        """)
    List<Pedido> findPorComprador(@Param("usuarioId") Long usuarioId);

    long countByEstadoPedido(String estadoPedido);

    @Query("SELECT p.empresa.id, COALESCE(SUM(p.totalPedido), 0) FROM Pedido p WHERE p.empresa IS NOT NULL AND p.esPrueba = false GROUP BY p.empresa.id")
    List<Object[]> sumVentasPorEmpresa();

    /** NP-22: pedidos de tienda propia pendientes, sin pago en pasarela, con reserva vencida. */
    @Query("""
        SELECT p FROM Pedido p
        WHERE p.empresa.id = :empresaId
          AND p.estadoPedido = 'PENDIENTE'
          AND p.fechaPedido < :corte
          AND p.metodoPago IN ('SINPE_MOVIL', 'TRANSFERENCIA', 'EFECTIVO')
          AND p.metodoEnvio IN ('DOMICILIO', 'RETIRO')
          AND NOT EXISTS (SELECT 1 FROM Pago g WHERE g.pedido = p)
        ORDER BY p.fechaPedido ASC
        """)
    List<Pedido> findTiendaPendientesVencidos(@Param("empresaId") Long empresaId,
                                              @Param("corte") java.time.LocalDateTime corte,
                                              Pageable pageable);


    /** Extensión de impago: ¿el pedido es de la empresa y se creó en la ventana de gracia [desde, hasta)? */
    @Query("SELECT COUNT(p) FROM Pedido p WHERE p.id = :id AND p.empresa.id = :empresaId "
         + "AND p.fechaPedido >= :desde AND p.fechaPedido < :hasta")
    long countGestionableEnGracia(@Param("id") Long id, @Param("empresaId") Long empresaId,
                                  @Param("desde") java.time.LocalDateTime desde,
                                  @Param("hasta") java.time.LocalDateTime hasta);

    @Query("SELECT p FROM Pedido p WHERE p.empresa.id = :empresaId "
         + "AND p.fechaPedido >= :desde AND p.fechaPedido < :hasta ORDER BY p.fechaPedido DESC")
    List<Pedido> findCreadosEnGracia(@Param("empresaId") Long empresaId,
                                     @Param("desde") java.time.LocalDateTime desde,
                                     @Param("hasta") java.time.LocalDateTime hasta,
                                     org.springframework.data.domain.Pageable pageable);

    // ── Fase 2 fiscal: factura que cada negocio le emite a HotClick por la quincena ─────────────────────────────

    /** Pedidos de UN negocio en la quincena (mismos estados que la liquidación). Acotado por Pageable. */
    @Query("""
        SELECT p FROM Pedido p
        WHERE p.empresa.id = :empresaId
          AND p.fechaPedido >= :desde AND p.fechaPedido < :hasta
          AND p.estadoPedido IN :estados
          AND p.esPrueba = false
        ORDER BY p.id
        """)
    List<Pedido> pedidosParaFacturaNegocio(@Param("empresaId") Long empresaId,
                                           @Param("desde") java.time.LocalDateTime desde,
                                           @Param("hasta") java.time.LocalDateTime hasta,
                                           @Param("estados") Collection<String> estados,
                                           Pageable pageable);

    /** Ventas por producto (id, nombre, CAByS, cantidad, subtotal) de UN negocio en la quincena. Acotado por Pageable. */
    @Query("""
        SELECT pr.id, pr.nombreProducto, pr.codigoCabys, SUM(i.cantidad), SUM(i.subtotalItem)
        FROM PedidoItem i JOIN i.pedido p JOIN i.producto pr
        WHERE p.empresa.id = :empresaId
          AND p.fechaPedido >= :desde AND p.fechaPedido < :hasta
          AND p.estadoPedido IN :estados
          AND p.esPrueba = false
        GROUP BY pr.id, pr.nombreProducto, pr.codigoCabys
        ORDER BY SUM(i.subtotalItem) DESC
        """)
    List<Object[]> productosParaFacturaNegocio(@Param("empresaId") Long empresaId,
                                               @Param("desde") java.time.LocalDateTime desde,
                                               @Param("hasta") java.time.LocalDateTime hasta,
                                               @Param("estados") Collection<String> estados,
                                               Pageable pageable);

    /** Negocios con ventas en la quincena (sin la empresa plataforma). Acotado por Pageable. */
    @Query("""
        SELECT DISTINCT p.empresa.id FROM Pedido p
        WHERE p.fechaPedido >= :desde AND p.fechaPedido < :hasta
          AND p.estadoPedido IN :estados
          AND p.esPrueba = false
          AND p.empresa.id <> :plataformaId
        ORDER BY p.empresa.id
        """)
    List<Long> empresasConVentasParaFacturaNegocio(@Param("desde") java.time.LocalDateTime desde,
                                                   @Param("hasta") java.time.LocalDateTime hasta,
                                                   @Param("estados") Collection<String> estados,
                                                   @Param("plataformaId") Long plataformaId,
                                                   Pageable pageable);
}
