package com.hotclick.service.copilot;

import com.hotclick.model.Usuario;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.utils.Constants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Consultas de clientes del Copilot admin. El texto va al modelo: los clientes salen como «Cliente N»
 * ({@link AiCopilotAliasClientes}), sin nombres, correos ni teléfonos.
 * Los pedidos cobrados usan AiCopilotEstados.COBRADOS y zona CR.
 */
@Component
class AiCopilotClientesQueries {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private AiCopilotAliasClientes aliasClientes;

    /** Top 3 clientes por cada uno de los productos más vendidos (90d) — responde "quién me compra tal producto". */
    String getClientesPorProductoData(Long empresaId) {
        LocalDateTime hace90d = LocalDate.now(Constants.ZONA_CR).minusDays(90).atStartOfDay();
        String sql = """
            WITH ventas AS (
                SELECT p.nombre_producto, ped.fk_id_usuario_final AS id_cliente,
                       COUNT(*) AS veces,
                       ROW_NUMBER() OVER (PARTITION BY p.nombre_producto ORDER BY COUNT(*) DESC) AS rn
                FROM hot_click_pedido_item_tb pi
                JOIN hot_click_pedido_tb ped ON pi.fk_id_pedido = ped.id_pedido
                JOIN hot_click_producto_tb p ON pi.fk_id_producto = p.id_producto
                WHERE ped.fk_id_empresa = ? AND ped.fecha_pedido >= ?
                  AND ped.estado_pedido IN (%s) AND ped.es_prueba = false
                GROUP BY p.nombre_producto, ped.fk_id_usuario_final
            ),
            top_productos AS (
                SELECT nombre_producto, SUM(veces) AS total_veces
                FROM ventas GROUP BY nombre_producto ORDER BY total_veces DESC LIMIT 6
            )
            SELECT v.nombre_producto, v.id_cliente, v.veces
            FROM ventas v
            JOIN top_productos tp ON tp.nombre_producto = v.nombre_producto
            WHERE v.rn <= 3
            ORDER BY tp.total_veces DESC, v.nombre_producto, v.veces DESC
            """.formatted(AiCopilotEstados.COBRADOS);
        var filas = jdbc.queryForList(sql, empresaId, hace90d);
        if (filas.isEmpty()) return "";
        var alias = aliasClientes.porUsuario(empresaId);

        StringBuilder sb = new StringBuilder("\nClientes recurrentes por producto (90d):\n");
        String productoActual = null;
        for (var f : filas) {
            String nombreProducto = (String) f.get("nombre_producto");
            if (!nombreProducto.equals(productoActual)) {
                sb.append(String.format("  %s:%n", nombreProducto));
                productoActual = nombreProducto;
            }
            sb.append(String.format("    - %s (%s compras)%n",
                AiCopilotAliasClientes.de(alias, f.get("id_cliente")), f.get("veces")));
        }
        return sb.toString();
    }

    /** Lista de clientes del negocio (compraron al menos una vez, o se registraron con esta empresa). */
    String getClientesData(Long empresaId) {
        var alias = aliasClientes.porUsuario(empresaId);
        List<Usuario> clientes = usuarioRepository.findClientesByEmpresa(empresaId).stream()
            .filter(c -> AiCopilotAliasClientes.esCliente(alias, c.getId()))
            .toList();
        if (clientes.isEmpty()) return "Todavía no hay clientes registrados en este negocio.";

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Tenés %d cliente%s:%n", clientes.size(), clientes.size() == 1 ? "" : "s"));
        clientes.stream().limit(20).forEach(c -> sb.append("  - ")
            .append(AiCopilotAliasClientes.de(alias, c.getId()))
            .append("\n"));
        if (clientes.size() > 20) sb.append("  ... y ").append(clientes.size() - 20).append(" más\n");
        return sb.toString();
    }
}
