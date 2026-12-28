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
 */
@Component
class AiCopilotReporteQueries {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AiCopilotStockQueries stockQueries;

    String getReporteNegocio(Long empresaId, JsonNode args) {
        String periodo = args != null && args.hasNonNull("periodo") ? args.get("periodo").asText() : "30d";
        LocalDateTime inicio;
        String etiqueta;
        String tituloTop;
        String vacioTop;
        switch (periodo) {
            case "hoy" -> {
                inicio = LocalDate.now(Constants.ZONA_CR).atStartOfDay();
                etiqueta = "hoy";
                tituloTop = "Top de hoy";
                vacioTop = "Sin ventas hoy.\n";
            }
            case "7d" -> {
                inicio = LocalDateTime.now(Constants.ZONA_CR).minusDays(7);
                etiqueta = "7d";
                tituloTop = "Top 7 días";
                vacioTop = "Sin ventas en 7 días.\n";
            }
            default -> {
                inicio = LocalDateTime.now(Constants.ZONA_CR).minusDays(30);
                etiqueta = "30d";
                tituloTop = "Top 30 días";
                vacioTop = "Sin ventas en 30 días.\n";
            }
        }
        String filtroFecha = "hoy".equals(etiqueta) ? "DATE(fecha_pedido) = ?" : "fecha_pedido >= ?";
        Map<String, Object> kpis = jdbc.queryForMap(
            "SELECT COUNT(*) as pedidos, COALESCE(SUM(total_pedido),0) as ingresos "
                + "FROM hot_click_pedido_tb WHERE fk_id_empresa = ? AND " + filtroFecha
                + " AND estado_pedido IN ('PAGADO','CONFIRMADO','PREPARANDO','EN_PREPARACION',"
                + "'ENVIADO','LISTO_RETIRO','ENTREGADO','COMPLETADO') AND es_prueba = false",
            empresaId, inicio);
        StringBuilder sb = new StringBuilder();
        sb.append("Reporte ").append(etiqueta).append('\n');
        sb.append(String.format("Pedidos: %s / ingresos ₡%s%n",
            kpis.get("pedidos"), FormatoColones.miles((Number) kpis.get("ingresos"))));
        sb.append(topVentas(empresaId, inicio, tituloTop, vacioTop));
        sb.append(stockQueries.getInventarioData(empresaId));
        sb.append(stockQueries.getProductosSinVentaData(empresaId));
        return sb.toString();
    }

    private String topVentas(Long empresaId, LocalDateTime inicio, String titulo, String vacio) {
        var top = jdbc.queryForList("""
            SELECT pi.fk_id_producto, p.nombre_producto, SUM(pi.cantidad) as veces, SUM(pi.subtotal_item) as total
            FROM hot_click_pedido_item_tb pi
            JOIN hot_click_pedido_tb ped ON pi.fk_id_pedido = ped.id_pedido
            JOIN hot_click_producto_tb p ON pi.fk_id_producto = p.id_producto
            WHERE ped.fk_id_empresa = ? AND ped.fecha_pedido >= ?
              AND ped.estado_pedido IN ('PAGADO','CONFIRMADO','PREPARANDO','EN_PREPARACION',
              'ENVIADO','LISTO_RETIRO','ENTREGADO','COMPLETADO') AND ped.es_prueba = false
            GROUP BY pi.fk_id_producto, p.nombre_producto
            ORDER BY veces DESC, p.nombre_producto, pi.fk_id_producto LIMIT 5
            """, empresaId, inicio);
        if (top.isEmpty()) return vacio;
        StringBuilder sb = new StringBuilder(titulo + ":\n");
        top.forEach(p -> sb.append(String.format("  - %s: %s uds / ₡%s%n",
            p.get("nombre_producto"), p.get("veces"), FormatoColones.miles((Number) p.get("total")))));
        return sb.toString();
    }
}
