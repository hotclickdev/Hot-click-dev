package com.hotclick.repository;

import com.hotclick.model.RutaEntregaPedido;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RutaEntregaPedidoRepository extends JpaRepository<RutaEntregaPedido, Long> {

    /** Ids de los pedidos dados que ya están en una ruta vigente (no revocada y sin vencer). */
    @Query("SELECT p.pedido.id FROM RutaEntregaPedido p WHERE p.pedido.id IN :ids "
        + "AND p.ruta.revocada = false AND p.ruta.expiraEn > :ahora")
    List<Long> pedidosEnRutaActiva(@Param("ids") Collection<Long> ids, @Param("ahora") LocalDateTime ahora);

    /** Parada de la ruta para ese pedido; vacía si el pedido no es de esa ruta (aislamiento por token). */
    @Query("SELECT p FROM RutaEntregaPedido p WHERE p.ruta.id = :rutaId AND p.pedido.id = :pedidoId")
    Optional<RutaEntregaPedido> deRuta(@Param("rutaId") Long rutaId, @Param("pedidoId") Long pedidoId);
}
