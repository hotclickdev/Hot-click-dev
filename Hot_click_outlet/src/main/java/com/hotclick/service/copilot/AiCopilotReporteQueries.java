package com.hotclick.service.copilot;

import com.fasterxml.jackson.databind.JsonNode;
import com.hotclick.utils.Constants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.text.DecimalFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * Reporte operativo del copilot (siempre disponible, no depende del feature de finanzas).
 * Mismos estados cobrados y zona horaria de Costa Rica que las demás consultas del copilot.
 */
@Component
class AiCopilotReporteQueries {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AiCopilotStockQueries stockQueries;

    String getReporteNegocio(Long empresaId, JsonNode args) {
        return getReporteNegocio(empresaId, args, true);
    }

    String getReporteNegocio(Long empresaId, JsonNode args, boolean conExistencias) {
        String periodo = args != null && args.hasNonNull("periodo") ? args.get("periodo").asText() : "30d";
        LocalDate hoy = LocalDate.now(Constants.ZONA_CR);
        LocalDateTime desde = switch (periodo) {
            case "hoy" -> hoy.atStartOfDay();
            case "7d" -> hoy.minusDays(7).atStartOfDay();
            default -> hoy.minusDays(30).atStartOfDay();
        };
        DecimalFormat fmt = new DecimalFormat("#,###");
        Map<String, Object> kpis = jdbc.queryForMap(
            "SELECT COUNT(*) as pedidos, COALESCE(SUM(total_pedido),0) as ingresos "
                + "FROM hot_click_pedido_tb WHERE fk_id_empresa = ? AND fecha_pedido >= ? "
                + "AND estado_pedido IN (" + AiCopilotEstados.COBRADOS + ") AND es_prueba = false",
            empresaId, desde);
        StringBuilder sb = new StringBuilder();
        sb.append("Reporte ").append(periodo).append('\n');
        sb.append(String.format("Pedidos: %s / ingresos ₡%s%n", kpis.get("pedidos"), fmt.format(kpis.get("ingresos"))));
        sb.append(topVentas(empresaId, fmt));
        if (conExistencias) {
            sb.append(stockQueries.getInventarioData(empresaId));
            sb.append(stockQueries.getProductosSinVentaData(empresaId));
        }
        return sb.toString();
    }

    private String topVentas(Long empresaId, DecimalFormat fmt) {
        LocalDateTime hace30d = LocalDate.now(Constants.ZONA_CR).minusDays(30).atStartOfDay();
        var top = jdbc.queryForList("""
            SELECT p.nombre_producto, SUM(pi.cantidad) as veces, SUM(pi.subtotal_item) as total
            FROM hot_click_pedido_item_tb pi
            JOIN hot_click_pedido_tb ped ON pi.fk_id_pedido = ped.id_pedido
            JOIN hot_click_producto_tb p ON pi.fk_id_producto = p.id_producto
            WHERE ped.fk_id_empresa = ? AND ped.fecha_pedido >= ?
              AND ped.estado_pedido IN (%s) AND ped.es_prueba = false
            GROUP BY p.nombre_producto ORDER BY veces DESC LIMIT 5
            """.formatted(AiCopilotEstados.COBRADOS), empresaId, hace30d);
        if (top.isEmpty()) return "Sin ventas en 30 días.\n";
        StringBuilder sb = new StringBuilder("Top 30 días:\n");
        top.forEach(p -> sb.append(String.format("  - %s: %s uds / ₡%s%n",
            p.get("nombre_producto"), p.get("veces"), fmt.format(p.get("total")))));
        return sb.toString();
    }
}
