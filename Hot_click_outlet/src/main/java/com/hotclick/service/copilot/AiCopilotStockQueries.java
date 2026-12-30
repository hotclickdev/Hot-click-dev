package com.hotclick.service.copilot;

import com.hotclick.service.InventoryForecastService;
import com.hotclick.utils.Constants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Consultas de stock e inventario del Copilot admin.
 * Extraído de AiCopilotDataQueries; los pedidos cobrados usan AiCopilotEstados.COBRADOS y zona CR.
 */
@Component
class AiCopilotStockQueries {

    private static final int DESCUENTO_SUGERIDO_PCT = 15;

    @Autowired private JdbcTemplate jdbc;
    @Autowired private InventoryForecastService inventoryForecastService;

    /** Productos activos sin ventas en 60+ días — reutiliza el cálculo de InventoryForecastService (F21). */
    String getProductosSinVentaData(Long empresaId) {
        var lentos = inventoryForecastService.productosLentosMovimiento(empresaId);
        if (lentos.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\nProductos sin ventas recientes (60+ días):\n");
        lentos.stream().limit(8).forEach(p -> sb.append(String.format("  - %s: stock %s, %s%n",
            p.get("nombre_producto"), p.get("stock_actual"), textoSinVenta(p.get("fecha_ultima_venta")))));
        return sb.toString();
    }

    String diasDesde(Object fecha) {
        LocalDateTime momento;
        if (fecha instanceof java.sql.Timestamp ts)   momento = ts.toLocalDateTime();
        else if (fecha instanceof LocalDateTime ldt)   momento = ldt;
        else return "nunca registrada";
        return ChronoUnit.DAYS.between(
            momento.atZone(Constants.ZONA_CR),
            ZonedDateTime.now(Constants.ZONA_CR)) + " días";
    }

    /** Texto legible para el asistente cuando el producto nunca tuvo ventas. */
    String textoSinVenta(Object fecha) {
        if (!(fecha instanceof java.sql.Timestamp) && !(fecha instanceof LocalDateTime)) {
            return "sin ventas registradas";
        }
        return "última venta hace " + diasDesde(fecha);
    }

    /** Frase para la lista de descuentos: evita «sin venta hace nunca registrada». */
    private static String fraseSinVenta(Object diasSinVenta) {
        return "nunca registrada".equals(diasSinVenta)
            ? "sin ventas registradas"
            : "sin venta hace " + diasSinVenta;
    }

    /** Precio en colones con separador de miles; muestra la oferta si es válida. */
    private static String precioTxt(Object precio, Object oferta) {
        NumberFormat nf = NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-CR"));
        if (!(precio instanceof Number pnum)) return "precio no disponible";
        String base = "₡" + nf.format(pnum.longValue());
        if (oferta instanceof Number onum && onum.doubleValue() > 0 && onum.doubleValue() < pnum.doubleValue()) {
            return base + " (oferta: ₡" + nf.format(onum.longValue()) + ")";
        }
        return base;
    }

    String getInventarioData(Long empresaId) {
        String sqlBajo = """
            SELECT nombre_producto, stock_actual, COALESCE(stock_minimo, 3) AS stock_minimo, precio_venta, precio_oferta
            FROM hot_click_producto_tb
            WHERE fk_id_empresa = ? AND fk_id_estado = 1 AND visible_catalogo = TRUE AND vendido = FALSE
              AND COALESCE(es_personalizado, false) = false
              AND stock_actual <= COALESCE(stock_minimo, 3)
            ORDER BY stock_actual ASC LIMIT 11
            """;
        String sqlTotal = """
            SELECT COUNT(*) as total, COALESCE(SUM(stock_actual), 0) as unidades
            FROM hot_click_producto_tb
            WHERE fk_id_empresa = ? AND fk_id_estado = 1 AND visible_catalogo = TRUE AND vendido = FALSE
            """;
        var bajo    = jdbc.queryForList(sqlBajo, empresaId);
        var total   = jdbc.queryForMap(sqlTotal, empresaId);
        boolean hayMas = bajo.size() > 10;
        var visibles = bajo.stream().limit(10).toList();
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("Catálogo activo: %s productos / %s unidades en stock%n",
            total.get("total"), total.get("unidades")));
        if (!visibles.isEmpty()) {
            sb.append("Productos con stock crítico:\n");
            visibles.forEach(p -> sb.append(String.format("  - %s: %s unidades (mínimo: %s) — %s%n",
                p.get("nombre_producto"), p.get("stock_actual"),
                p.get("stock_minimo"), precioTxt(p.get("precio_venta"), p.get("precio_oferta")))));
            if (hayMas) sb.append("  Y hay más productos con stock crítico.\n");
        } else {
            sb.append("No hay productos con stock crítico.\n");
        }
        return sb.toString();
    }

    List<Map<String, Object>> getProductosSinVentaAccionables(Long empresaId) {
        return inventoryForecastService.productosLentosMovimiento(empresaId).stream()
            .limit(8)
            .map(p -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id",             p.get("id_producto"));
                m.put("nombre",         p.get("nombre_producto"));
                m.put("stock",          p.get("stock_actual"));
                m.put("diasSinVenta",   diasDesde(p.get("fecha_ultima_venta")));
                m.put("descuentoSugeridoPct", DESCUENTO_SUGERIDO_PCT);
                return m;
            })
            .toList();
    }

    String getRecomendacionesData(Long empresaId) {
        StringBuilder sb = new StringBuilder();
        var enRiesgo = inventoryForecastService.productosEnRiesgo(empresaId);
        if (!enRiesgo.isEmpty()) {
            sb.append("Productos con stock en riesgo (reabastecer pronto):\n");
            enRiesgo.stream().limit(8).forEach(p -> sb.append(String.format("  - %s: stock %s (mínimo %s)%n",
                p.get("nombre_producto"), p.get("stock_actual"), p.get("stock_minimo"))));
        }
        var lentos = getProductosSinVentaAccionables(empresaId);
        if (!lentos.isEmpty()) {
            sb.append("\nProductos candidatos a descuento (sin ventas en 60+ días):\n");
            lentos.forEach(p -> sb.append(String.format("  - %s: stock %s, %s, descuento sugerido %s%%%n",
                p.get("nombre"), p.get("stock"), fraseSinVenta(p.get("diasSinVenta")), p.get("descuentoSugeridoPct"))));
        }
        if (sb.isEmpty()) {
            sb.append("No hay recomendaciones urgentes en este momento — el negocio está en buen estado.");
        }
        return sb.toString();
    }

    List<Map<String, Object>> getStockCriticoAccionable(Long empresaId) {
        return inventoryForecastService.productosEnRiesgo(empresaId).stream()
            .limit(4)
            .map(p -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", p.get("id_producto"));
                m.put("nombre", p.get("nombre_producto"));
                m.put("stock", p.get("stock_actual"));
                m.put("minimo", p.get("stock_minimo"));
                return m;
            })
            .toList();
    }

    List<Map<String, Object>> getReponerMasAccionable(Long empresaId) {
        LocalDateTime hace30d = LocalDate.now(Constants.ZONA_CR).minusDays(30).atStartOfDay();
        return jdbc.queryForList("""
            SELECT p.id_producto, p.nombre_producto, p.stock_actual, p.stock_minimo,
                   SUM(pi.cantidad) AS uds
            FROM hot_click_pedido_item_tb pi
            JOIN hot_click_pedido_tb ped ON pi.fk_id_pedido = ped.id_pedido
            JOIN hot_click_producto_tb p ON pi.fk_id_producto = p.id_producto
            WHERE ped.fk_id_empresa = ? AND ped.fecha_pedido >= ?
              AND ped.estado_pedido IN (%s) AND ped.es_prueba = false
              AND p.fk_id_estado = 1 AND p.visible_catalogo = TRUE AND p.vendido = FALSE
              AND COALESCE(p.es_personalizado, false) = false
              AND p.stock_actual <= COALESCE(p.stock_minimo, 5)
            GROUP BY p.id_producto, p.nombre_producto, p.stock_actual, p.stock_minimo
            ORDER BY uds DESC
            LIMIT 4
            """.formatted(AiCopilotEstados.COBRADOS), empresaId, hace30d).stream()
            .map(p -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", p.get("id_producto"));
                m.put("nombre", p.get("nombre_producto"));
                m.put("stock", p.get("stock_actual"));
                m.put("udsVendidas", p.get("uds"));
                return m;
            })
            .toList();
    }

    Map<String, Object> getInsights(Long empresaId) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("lentos", getProductosSinVentaAccionables(empresaId).stream().limit(4).toList());
        m.put("enRiesgo", getStockCriticoAccionable(empresaId));
        m.put("reponerMas", getReponerMasAccionable(empresaId));
        return m;
    }
}
