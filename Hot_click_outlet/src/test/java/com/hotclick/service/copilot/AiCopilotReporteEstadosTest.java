package com.hotclick.service.copilot;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.service.crm.CrmAdminService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.lang.reflect.Field;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El reporte del asistente cuenta todas las ventas cobradas (estados de CrmAdminService.ESTADOS_PAGADOS,
 * incluidas las que se están preparando, enviando o esperando retiro), con «hoy» calculado en
 * la zona de Costa Rica y no con el reloj de la base de datos.
 */
@DisplayName("Reporte del copilot: estados cobrados y periodos en zona CR")
class AiCopilotReporteEstadosTest {

    private static final Pattern ESTADOS_EN_SQL = Pattern.compile("estado_pedido IN \\(([^)]*)\\)");
    private static final ObjectMapper JSON = new ObjectMapper();

    /** JdbcTemplate que anota las consultas en vez de tocar base de datos. */
    static final class JdbcQueAnota extends JdbcTemplate {
        String sqlKpis;
        Object[] argsKpis;
        String sqlTop;
        Object[] argsTop;
        List<Map<String, Object>> filasTop = List.of();

        @Override
        public Map<String, Object> queryForMap(String sql, Object... args) {
            sqlKpis = sql;
            argsKpis = args;
            Map<String, Object> fila = new HashMap<>();
            fila.put("pedidos", 3L);
            fila.put("ingresos", 6200L);
            return fila;
        }

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            sqlTop = sql;
            argsTop = args;
            return filasTop;
        }
    }

    /** Stock que no aporta texto al reporte. */
    static final class StockFalso extends AiCopilotStockQueries {
        @Override String getInventarioData(Long empresaId) { return ""; }
        @Override String getProductosSinVentaData(Long empresaId) { return ""; }
    }

    private record ReporteConEspia(JdbcQueAnota jdbc, String reporte) {}

    private ReporteConEspia generar(Long empresaId, String periodo, List<Map<String, Object>> top) throws Exception {
        JdbcQueAnota jdbc = new JdbcQueAnota();
        jdbc.filasTop = top != null ? top : List.of();
        AiCopilotReporteQueries queries = new AiCopilotReporteQueries();
        inyecta(queries, "jdbc", jdbc);
        inyecta(queries, "stockQueries", new StockFalso());
        String reporte = queries.getReporteNegocio(empresaId,
            periodo != null ? JSON.valueToTree(Map.of("periodo", periodo)) : null);
        return new ReporteConEspia(jdbc, reporte);
    }

    private static void inyecta(Object destino, String campo, Object valor) throws Exception {
        Field f = destino.getClass().getDeclaredField(campo);
        f.setAccessible(true);
        f.set(destino, valor);
    }

    /** Estados dentro del IN(...) de una consulta, como set para comparar con ESTADOS_PAGADOS. */
    private static Set<String> estadosDe(String sql) {
        Matcher m = ESTADOS_EN_SQL.matcher(sql);
        assertThat(m.find()).as("IN de estados en " + sql).isTrue();
        Set<String> estados = new LinkedHashSet<>();
        for (String crudo : m.group(1).split(",")) {
            estados.add(crudo.trim().replace("'", ""));
        }
        return estados;
    }

    private static void cercaDe(LocalDateTime real, LocalDateTime esperado) {
        assertThat(Math.abs(ChronoUnit.SECONDS.between(
            real.atZone(Constants.ZONA_CR), esperado.atZone(Constants.ZONA_CR)))).isLessThanOrEqualTo(10);
    }

    @Test
    @DisplayName("Las dos consultas usan exactamente los estados cobrados de CrmAdminService")
    void estadosCobrados() throws Exception {
        ReporteConEspia r = generar(7L, "30d", List.of());
        assertThat(estadosDe(r.jdbc().sqlKpis)).isEqualTo(CrmAdminService.ESTADOS_PAGADOS);
        assertThat(estadosDe(r.jdbc().sqlTop)).isEqualTo(CrmAdminService.ESTADOS_PAGADOS);
        assertThat(r.jdbc().sqlKpis).contains("es_prueba = false");
        assertThat(r.jdbc().sqlTop).contains("es_prueba = false");
        assertThat(CrmAdminService.ESTADOS_PAGADOS).contains("EN_PREPARACION", "ENVIADO", "LISTO_RETIRO");
    }

    @Test
    @DisplayName("«hoy» va desde el inicio del día en Costa Rica, con el mismo rango por fecha en ambas consultas")
    void hoyUsaInicioDelDiaDeCostaRica() throws Exception {
        ReporteConEspia r = generar(7L, "hoy", List.of());
        LocalDateTime inicioEsperado = LocalDate.now(Constants.ZONA_CR).atStartOfDay();
        assertThat(r.jdbc().argsKpis[1]).isEqualTo(inicioEsperado);
        assertThat(r.jdbc().argsTop[1]).isEqualTo(inicioEsperado);
        // Ambas consultas usan el mismo predicado por rango (aprovecha el índice de fecha_pedido),
        // sin DATE() ni NOW()/CURRENT_DATE.
        assertThat(r.jdbc().sqlKpis).contains("fecha_pedido >= ?")
            .doesNotContain("DATE(").doesNotContain("CURRENT_DATE");
        assertThat(r.jdbc().sqlTop).contains("ped.fecha_pedido >= ?")
            .doesNotContain("NOW()").doesNotContain("DATE(");
        assertThat(r.reporte()).contains("Reporte hoy").contains("Sin ventas hoy.");
    }

    @Test
    @DisplayName("«7d» parte de ahora menos 7 días en zona CR, sin NOW()")
    void sieteDias() throws Exception {
        ReporteConEspia r = generar(7L, "7d", List.of());
        cercaDe((LocalDateTime) r.jdbc().argsKpis[1], LocalDateTime.now(Constants.ZONA_CR).minusDays(7));
        cercaDe((LocalDateTime) r.jdbc().argsTop[1], LocalDateTime.now(Constants.ZONA_CR).minusDays(7));
        assertThat(r.jdbc().sqlKpis).contains("fecha_pedido >= ?").doesNotContain("NOW()");
        assertThat(r.reporte()).contains("Reporte 7d").contains("Sin ventas en 7 días.");
    }

    @Test
    @DisplayName("«30d» parte de ahora menos 30 días y el top deja de forzar 30 días propios")
    void treintaDias() throws Exception {
        ReporteConEspia r = generar(7L, "30d", List.of());
        cercaDe((LocalDateTime) r.jdbc().argsKpis[1], LocalDateTime.now(Constants.ZONA_CR).minusDays(30));
        cercaDe((LocalDateTime) r.jdbc().argsTop[1], LocalDateTime.now(Constants.ZONA_CR).minusDays(30));
        assertThat(r.reporte()).contains("Reporte 30d").contains("Sin ventas en 30 días.");
    }

    @Test
    @DisplayName("Periodo desconocido: calcula 30 días y el título dice 30d, no lo que llegó")
    void periodoDesconocido() throws Exception {
        ReporteConEspia r = generar(7L, "15d", List.of());
        cercaDe((LocalDateTime) r.jdbc().argsKpis[1], LocalDateTime.now(Constants.ZONA_CR).minusDays(30));
        assertThat(r.reporte()).contains("Reporte 30d").doesNotContain("15d").contains("Sin ventas en 30 días.");
    }

    @Test
    @DisplayName("Sin argumentos usa 30 días")
    void sinArgumentos() throws Exception {
        ReporteConEspia r = generar(7L, null, List.of());
        cercaDe((LocalDateTime) r.jdbc().argsKpis[1], LocalDateTime.now(Constants.ZONA_CR).minusDays(30));
        assertThat(r.reporte()).contains("Reporte 30d").contains("Sin ventas en 30 días.");
    }

    @Test
    @DisplayName("Top agrupa por id y nombre, desempata por nombre e id, y formatea con miles")
    void topConVentas() throws Exception {
        Map<String, Object> fila = new HashMap<>();
        fila.put("fk_id_producto", 12L);
        fila.put("nombre_producto", "Taladro");
        fila.put("veces", 7L);
        fila.put("total", 1_250_000L);
        ReporteConEspia r = generar(7L, "hoy", List.of(fila));
        assertThat(r.jdbc().sqlTop).contains("GROUP BY pi.fk_id_producto, p.nombre_producto")
            .contains("ORDER BY veces DESC, p.nombre_producto, pi.fk_id_producto");
        assertThat(r.reporte()).contains("Top de hoy:").contains("Taladro: 7 uds / ₡1.250.000");
        assertThat(r.reporte()).contains("Pedidos: 3 / ingresos ₡6.200");
    }

    @Test
    @DisplayName("Sin ventas el top dice el periodo usado")
    void sinVentas() throws Exception {
        ReporteConEspia r = generar(7L, "30d", List.of());
        assertThat(r.reporte()).contains("Sin ventas en 30 días.");
    }
}
