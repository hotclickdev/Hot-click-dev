package com.hotclick.repository;

import com.hotclick.model.ComprobanteFiscal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ComprobanteFiscalRepository extends JpaRepository<ComprobanteFiscal, Long> {

    Optional<ComprobanteFiscal> findByClaveNumerica(String claveNumerica);

    Optional<ComprobanteFiscal> findByPedidoId(Long pedidoId);

    /**
     * Listado con filtro opcional por estado y rango de fecha de emisión OBLIGATORIO (no null):
     * en Postgres "? IS NULL" con un LocalDateTime null da "could not determine data type" (500).
     */
    @Query("SELECT c FROM ComprobanteFiscal c WHERE c.empresa.id = :empresaId " +
           "AND (:estado IS NULL OR c.estado = :estado) " +
           "AND c.fechaEmision >= :desde " +
           "AND c.fechaEmision <= :hasta")
    Page<ComprobanteFiscal> findByEmpresaIdConFiltros(
        @Param("empresaId") Long empresaId,
        @Param("estado") String estado,
        @Param("desde") LocalDateTime desde,
        @Param("hasta") LocalDateTime hasta,
        Pageable pageable);

    /** Comprobantes pendientes de consulta a Hacienda (retry job). */
    @Query("SELECT c FROM ComprobanteFiscal c WHERE c.empresa.id = :empresaId " +
           "AND c.estado IN ('PENDIENTE', 'PENDIENTE_CONFIG', 'ENVIADO', 'ERROR') AND c.intentosEnvio < 5")
    List<ComprobanteFiscal> findPendientesDeConsulta(@Param("empresaId") Long empresaId);

    /** Todos los pendientes de envío/consulta del sistema (para el cron global). */
    @Query("SELECT c FROM ComprobanteFiscal c WHERE c.estado IN ('PENDIENTE', 'ENVIADO') " +
           "AND c.intentosEnvio < 5 ORDER BY c.fechaEmision ASC")
    List<ComprobanteFiscal> findTodosPendientes();

    /**
     * Reclama el envío: solo una ejecución (async, polling o contingencia) gana, porque el UPDATE es
     * condicional al número de intentos que leyó. Devuelve 1 si lo reclamó.
     */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE ComprobanteFiscal c SET c.intentosEnvio = :intentos + 1 " +
           "WHERE c.id = :id AND c.estado IN ('PENDIENTE', 'PENDIENTE_CONFIG') " +
           "AND COALESCE(c.intentosEnvio, 0) = :intentos")
    int reclamarEnvio(@Param("id") Long id, @Param("intentos") int intentos);

    boolean existsByPedidoIdAndEstadoIn(Long pedidoId, List<String> estados);

    Optional<ComprobanteFiscal> findFirstByCompra_IdAndEstadoIn(Long compraId, Collection<String> estados);

    /**
     * Comprobantes en esos estados y tipos cuyo pedido, o algún paquete de su compra, quedó en uno de
     * los estados {@code sinVenta}. Solo lectura, para la revisión del admin de la plataforma.
     */
    @Query(value = "SELECT c FROM ComprobanteFiscal c LEFT JOIN FETCH c.pedido p "
            + "WHERE c.estado IN :estados AND c.tipo IN :tipos AND (p.estadoPedido IN :sinVenta "
            + "OR EXISTS (SELECT 1 FROM Pedido h WHERE h.compra = c.compra AND h.estadoPedido IN :sinVenta))",
           countQuery = "SELECT COUNT(c) FROM ComprobanteFiscal c LEFT JOIN c.pedido p "
            + "WHERE c.estado IN :estados AND c.tipo IN :tipos AND (p.estadoPedido IN :sinVenta "
            + "OR EXISTS (SELECT 1 FROM Pedido h WHERE h.compra = c.compra AND h.estadoPedido IN :sinVenta))")
    Page<ComprobanteFiscal> findDeVentasSinEfecto(
        @Param("estados") Collection<String> estados,
        @Param("tipos") Collection<String> tipos,
        @Param("sinVenta") Collection<String> sinVenta,
        Pageable pageable);
}
