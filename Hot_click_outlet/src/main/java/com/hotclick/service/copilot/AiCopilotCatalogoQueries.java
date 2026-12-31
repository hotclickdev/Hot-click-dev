package com.hotclick.service.copilot;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Consultas de catálogo del Copilot admin.
 * Cuenta el total real con los mismos filtros y lista los 20 más recientes.
 */
@Component
class AiCopilotCatalogoQueries {

    private static final String FILTROS = """
        fk_id_empresa = ? AND fk_id_estado = 1
          AND visible_catalogo = TRUE AND vendido = FALSE AND stock_actual > 0
        """;

    @Autowired private JdbcTemplate jdbc;

    String getCatalogoData(Long empresaId) {
        Integer total = jdbc.queryForObject(
            "SELECT COUNT(*) FROM hot_click_producto_tb WHERE " + FILTROS,
            Integer.class, empresaId);
        String sql = """
            SELECT nombre_producto, descripcion_corta, precio_venta, precio_oferta, en_oferta,
                   stock_actual, tags
            FROM hot_click_producto_tb
            WHERE\s""" + FILTROS + """
            ORDER BY id_producto DESC LIMIT 20
            """;
        var prods = jdbc.queryForList(sql, empresaId);
        return formatear(total, prods);
    }

    static String formatear(Integer total, List<Map<String, Object>> prods) {
        if (total == null || total == 0) {
            return "No tenés productos disponibles en el catálogo en este momento.";
        }
        StringBuilder sb = new StringBuilder();
        if (prods.size() < total) {
            sb.append(String.format(
                "Catálogo disponible: %d productos en total; se muestran los %d más recientes:%n",
                total, prods.size()));
        } else {
            sb.append(String.format("Catálogo disponible (%d productos):%n", total));
        }
        prods.forEach(p -> {
            Integer oferta = ofertaVigente(p);
            String txtOferta = oferta != null
                ? " (oferta: " + com.hotclick.utils.FormatoColones.colones(oferta) + ")" : "";
            sb.append(String.format("  - %s — %s%s | Stock: %s%n",
                p.get("nombre_producto"),
                com.hotclick.utils.FormatoColones.colones((Number) p.get("precio_venta")),
                txtOferta, p.get("stock_actual")));
            if (p.get("descripcion_corta") != null && !p.get("descripcion_corta").toString().isBlank()) {
                sb.append(String.format("    Desc: %s%n", p.get("descripcion_corta")));
            }
        });
        return sb.toString();
    }

    /** Misma regla que {@code OrderPricingService.precioEfectivo}: oferta activa, 0 < oferta < precio de venta. */
    static Integer ofertaVigente(Map<String, Object> p) {
        Number venta = (Number) p.get("precio_venta");
        Number oferta = (Number) p.get("precio_oferta");
        if (Boolean.TRUE.equals(p.get("en_oferta")) && oferta != null && oferta.intValue() > 0
                && venta != null && oferta.intValue() < venta.intValue()) {
            return oferta.intValue();
        }
        return null;
    }
}
