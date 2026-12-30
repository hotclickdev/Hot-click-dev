package com.hotclick.service.copilot;

import com.fasterxml.jackson.databind.JsonNode;
import com.hotclick.utils.Constants;
import com.hotclick.utils.FormatoColones;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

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

    /** Rango del reporte: el total y el top usan el mismo. */
    private record Periodo(String etiqueta, int dias, String tituloTop, String vacioTop) {
        static Periodo de(String pedido) {
            return switch (pedido) {
                case "hoy" -> new Periodo("hoy", 0, "Top de hoy", "Sin ventas hoy.\n");
                case "7d" -> new Periodo("7d", 7, "Top 7 días", "Sin ventas en 7 días.\n");
                default -> new Periodo("30d", 30, "Top 30 días", "Sin ventas en 30 días.\n");
            };
        }
    }

    String getReporteNegocio(Long empresaId, JsonNode args) {
        return getReporteNegocio(empresaId, args, true);
    }

    String getReporteNegocio(Long empresaId, JsonNode args, boolean conExistencias) {
        Periodo periodo = Periodo.de(args != null && args.hasNonNull("periodo") ? args.get("periodo").asText() : "30d");
        LocalDateTime desde = LocalDate.now(Constants.ZONA_CR).minusDays(periodo.dias()).atStartOfDay();
        Map<String, Object> kpis = jdbc.queryForMap(
            "SELECT COUNT(*) as pedidos, COALESCE(SUM(total_pedido),0) as ingresos "
                + "FROM hot_click_pedido_tb WHERE fk_id_empresa = ? AND fecha_pedido >= ? "
                + "AND estado_pedido IN (" + AiCopilotEstados.COBRADOS + ") AND es_prueba = false",
            empresaId, desde);
        StringBuilder sb = new StringBuilder();
        sb.append("Reporte ").append(periodo.etiqueta()).append('\n');
        sb.append(String.format("Pedidos: %s / ingresos ₡%s%n",
            kpis.get("pedidos"), FormatoColones.miles((Number) kpis.get("ingresos"))));
        sb.append(topVentas(empresaId, desde, periodo));
        if (conExistencias) {
            sb.append(stockQueries.getInventarioData(empresaId));
            sb.append(stockQueries.getProductosSinVentaData(empresaId));
        }
        return sb.toString();
    }

    private String topVentas(Long empresaId, LocalDateTime desde, Periodo periodo) {
        var top = jdbc.queryForList("""
            SELECT pi.fk_id_producto, p.nombre_producto, SUM(pi.cantidad) as veces, SUM(pi.subtotal_item) as total
            FROM hot_click_pedido_item_tb pi
            JOIN hot_click_pedido_tb ped ON pi.fk_id_pedido = ped.id_pedido
            JOIN hot_click_producto_tb p ON pi.fk_id_producto = p.id_producto
            WHERE ped.fk_id_empresa = ? AND ped.fecha_pedido >= ?
              AND ped.estado_pedido IN (%s) AND ped.es_prueba = false
            GROUP BY pi.fk_id_producto, p.nombre_producto
            ORDER BY veces DESC, p.nombre_producto, pi.fk_id_producto LIMIT 5
            """.formatted(AiCopilotEstados.COBRADOS), empresaId, desde);
        if (top.isEmpty()) return periodo.vacioTop();
        StringBuilder sb = new StringBuilder(periodo.tituloTop() + ":\n");
        top.forEach(p -> sb.append(String.format("  - %s: %s uds / ₡%s%n",
            p.get("nombre_producto"), p.get("veces"), FormatoColones.miles((Number) p.get("total")))));
        return sb.toString();
    }
}
