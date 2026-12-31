package com.hotclick.service.copilot;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Consultas de pedidos pendientes del Copilot admin.
 * Extraído bit-idéntico de AiCopilotDataQueries — no cambia comportamiento.
 */
@Component
class AiCopilotPedidosQueries {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AiCopilotAliasClientes aliasClientes;

    String getPedidosPendientesData(Long empresaId) {
        // Este texto va al modelo: el comprador sale como «Cliente N», sin nombre ni contacto.
        String sql = """
            SELECT p.id_pedido, p.numero_pedido, p.estado_pedido, p.total_pedido, p.fecha_pedido,
                   p.fk_id_usuario_final AS id_cliente
            FROM hot_click_pedido_tb p
            WHERE p.fk_id_empresa = ?
              AND p.estado_pedido IN ('PAGADO','PROCESANDO','PREPARANDO')
              AND p.es_prueba = false
            ORDER BY p.fecha_pedido ASC LIMIT 15
            """;
        var pedidos = jdbc.queryForList(sql, empresaId);
        if (pedidos.isEmpty()) return "No hay pedidos pendientes en este momento.\n";
        var alias = aliasClientes.porUsuario(empresaId);
        java.text.DecimalFormat fmt = new java.text.DecimalFormat("#,###");
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%d pedidos pendientes de despachar:%n", pedidos.size()));
        // El número es el que se ve en el panel; «#id» es el que usan las acciones del Copiloto.
        pedidos.forEach(p -> sb.append(String.format("  %s (#%s) [%s] ₡%s — %s%n",
            p.get("numero_pedido"), p.get("id_pedido"), p.get("estado_pedido"),
            fmt.format(p.get("total_pedido")),
            AiCopilotAliasClientes.de(alias, p.get("id_cliente")))));
        return sb.toString();
    }

    int countPedidosPendientes(Long empresaId) {
        String sql = """
            SELECT COUNT(*) FROM hot_click_pedido_tb
            WHERE fk_id_empresa = ? AND estado_pedido IN ('PAGADO','PROCESANDO','PREPARANDO')
              AND es_prueba = false
            """;
        Integer count = jdbc.queryForObject(sql, Integer.class, empresaId);
        return count != null ? count : 0;
    }
}
