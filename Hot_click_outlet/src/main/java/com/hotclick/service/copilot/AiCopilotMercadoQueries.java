package com.hotclick.service.copilot;

import com.hotclick.service.catalogo.CatalogoChatSql;
import com.hotclick.utils.FormatoColones;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Compara precios propios contra el catálogo público. Sin stock ni ventas de otros tenants.
 */
@Component
class AiCopilotMercadoQueries {

    /** Misma regla de OrderPricingService.precioEfectivo: la oferta aplica solo si está activa y 0 < oferta < venta. */
    private static final String PRECIO_EFECTIVO =
        "CASE WHEN p.en_oferta = TRUE AND p.precio_oferta > 0 AND p.precio_oferta < p.precio_venta "
            + "THEN p.precio_oferta ELSE p.precio_venta END";

    /**
     * Los «a cotizar» guardan ₡1 como precio de relleno: no participan en la comparación de precios.
     * COALESCE porque ambas columnas son nullable: sin él, NOT (NULL) excluye productos válidos.
     */
    private static final String NO_COTIZACION =
        "NOT (COALESCE(p.es_personalizado, FALSE) = TRUE AND UPPER(COALESCE(p.modo_precio_personalizado, '')) = 'COTIZACION')";

    @Autowired private JdbcTemplate jdbc;

    String compararCatalogoPublico(Long empresaId) {
        List<Map<String, Object>> propios = jdbc.queryForList(
            "SELECT p.nombre_producto, " + PRECIO_EFECTIVO + " AS precio, c.nombre_categoria "
            + "FROM hot_click_producto_tb p"
            + " LEFT JOIN hot_click_categoria_tb c ON p.fk_id_categoria = c.id_categoria"
            + " WHERE p.fk_id_empresa = ? AND p.fk_id_estado = 1"
            + " AND p.visible_catalogo = TRUE AND p.vendido = FALSE"
            + " AND " + NO_COTIZACION
            + " ORDER BY p.stock_actual DESC, p.id_producto LIMIT 6", empresaId);
        if (propios.isEmpty()) return "No hay productos propios para comparar.";
        StringBuilder sb = new StringBuilder("Vs catálogo público (solo precios, no stock ajeno):\n");
        propios.forEach(p -> sb.append(linea(empresaId, p)));
        return sb.toString();
    }

    private String linea(Long empresaId, Map<String, Object> propio) {
        long miPrecio = ((Number) propio.get("precio")).longValue();
        String nombre = String.valueOf(propio.get("nombre_producto"));
        String cat = propio.get("nombre_categoria") == null ? "" : String.valueOf(propio.get("nombre_categoria"));
        List<Long> publicos = preciosPublicosCategoria(empresaId, cat);
        String tipico = fraseVsTipico(publicos.size() < 3 ? -1 : percentilPrecio(miPrecio, publicos), cat);
        var pares = buscarSimilares(empresaId, nombre);
        if (pares.isEmpty()) {
            return String.format("  - %s (₡%s): %s%n", nombre, FormatoColones.miles(miPrecio), tipico);
        }
        Map<String, Object> otro = pares.get(0);
        long precioPub = ((Number) otro.get("precio")).longValue();
        String vs = miPrecio > precioPub ? "más caro" : miPrecio < precioPub ? "más barato" : "al mismo precio";
        return String.format("  - %s ₡%s vs público \"%s\" ₡%s → estás %s. %s%n",
            nombre, FormatoColones.miles(miPrecio), otro.get("nombre_producto"), FormatoColones.miles(precioPub), vs, tipico);
    }

    static int percentilPrecio(long miPrecio, List<Long> preciosPublicos) {
        if (preciosPublicos == null || preciosPublicos.isEmpty()) return -1;
        long menores = preciosPublicos.stream().filter(p -> p < miPrecio).count();
        long iguales = preciosPublicos.stream().filter(p -> p == miPrecio).count();
        return (int) Math.round(100.0 * (menores + iguales / 2.0) / preciosPublicos.size());
    }

    static String fraseVsTipico(int percentil, String categoria) {
        String cat = (categoria == null || categoria.isBlank()) ? "la categoría" : categoria;
        if (percentil < 0) return "No hay suficientes precios públicos en " + cat + " para el típico.";
        if (percentil >= 60) return "Estás más caro que el típico de " + cat + ".";
        if (percentil <= 40) return "Estás más barato que el típico de " + cat + ".";
        return "Estás cerca del típico de " + cat + ".";
    }

    private List<Long> preciosPublicosCategoria(Long empresaId, String categoria) {
        if (categoria == null || categoria.isBlank()) return List.of();
        String sql = "SELECT " + PRECIO_EFECTIVO + " AS precio "
            + "FROM hot_click_producto_tb p"
            + CatalogoChatSql.joins(true)
            + " WHERE " + CatalogoChatSql.whereVisible(true, false)
            + " AND " + NO_COTIZACION
            + " AND (p.fk_id_empresa IS NULL OR p.fk_id_empresa <> ?) "
            + " AND c.nombre_categoria = ? ORDER BY p.id_producto LIMIT 80";
        return jdbc.queryForList(sql, empresaId, categoria).stream()
            .map(r -> ((Number) r.get("precio")).longValue())
            .toList();
    }

    private List<Map<String, Object>> buscarSimilares(Long empresaId, String nombre) {
        String token = tokenBusqueda(nombre);
        String sql = "SELECT p.nombre_producto, " + PRECIO_EFECTIVO + " AS precio "
            + "FROM hot_click_producto_tb p"
            + CatalogoChatSql.joins(true)
            + " WHERE " + CatalogoChatSql.whereVisible(true, false)
            + " AND " + NO_COTIZACION
            + " AND (p.fk_id_empresa IS NULL OR p.fk_id_empresa <> ?) "
            + " AND p.nombre_producto ILIKE ? ORDER BY p.id_producto LIMIT 1";
        return jdbc.queryForList(sql, empresaId, "%" + token + "%");
    }

    static String tokenBusqueda(String nombre) {
        if (nombre == null || nombre.isBlank()) return "producto";
        String[] parts = nombre.trim().split("\\s+");
        for (String p : parts) {
            String limpio = p.replace("%", "").replace("_", "");
            if (limpio.length() >= 4) return limpio;
        }
        for (String p : parts) {
            String limpio = p.replace("%", "").replace("_", "");
            if (!limpio.isBlank()) return limpio;
        }
        return "producto";
    }
}
