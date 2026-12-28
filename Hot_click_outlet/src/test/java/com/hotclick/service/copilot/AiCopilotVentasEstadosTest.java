package com.hotclick.service.copilot;

import com.hotclick.service.InventoryForecastService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("El asistente cuenta todas las ventas cobradas con el día de Costa Rica")
class AiCopilotVentasEstadosTest {

    private static final LocalDateTime HOY_CR = LocalDate.now(Constants.ZONA_CR).atStartOfDay();

    private static final String ESTADOS = "'PAGADO','CONFIRMADO','PREPARANDO','EN_PREPARACION',"
        + "'ENVIADO','LISTO_RETIRO','ENTREGADO','COMPLETADO'";

    @Test
    @DisplayName("Una venta EN_PREPARACION hecha a las siete de la noche aparece en «Hoy»")
    void ventaEnPreparacionApareceEnHoy() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        AiCopilotVentasQueries ventas = ventasCon(jdbc);
        List<String> sqls = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        when(jdbc.queryForMap(anyString(), any(Long.class), any(LocalDateTime.class))).thenAnswer(inv -> {
            sqls.add(inv.getArgument(0));
            params.add(inv.getArgument(1));
            params.add(inv.getArgument(2));
            return Map.of("pedidos", 1, "ingresos", 7000);
        });
        when(jdbc.queryForList(anyString(), any(Object.class), any())).thenReturn(List.of());

        String datos = ventas.getVentasData(7L);

        assertThat(datos).contains("Hoy: 1 pedidos");
        assertThat(datos).contains("₡7\u00A0000");
        assertThat(sqls.get(0)).contains("estado_pedido IN (" + ESTADOS + ")");
        assertThat(sqls.get(0)).contains("es_prueba = false");
        assertThat(sqls.get(0)).doesNotContain("CURRENT_DATE").doesNotContain("NOW()");
        assertThat(params.get(0)).isEqualTo(7L);
        assertThat(params.get(1)).isInstanceOf(LocalDateTime.class);
        assertThat(params.get(1)).isEqualTo(HOY_CR);
    }

    @Test
    @DisplayName("Los rangos de 7 y 30 días también reciben la fecha como parámetro")
    void rangosUsanFechaDeCostaRicaComoParametro() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        AiCopilotVentasQueries ventas = ventasCon(jdbc);
        List<Object> rangos = new ArrayList<>();
        when(jdbc.queryForMap(anyString(), any(Long.class), any(LocalDateTime.class))).thenAnswer(inv -> {
            rangos.add(inv.getArgument(2));
            return Map.of("pedidos", 0, "ingresos", 0, "pedidos_7d", 0, "ingresos_7d", 0);
        });
        when(jdbc.queryForList(anyString(), any(Object.class), any())).thenAnswer(inv -> {
            rangos.add(inv.getArgument(2));
            return List.of();
        });

        ventas.getVentasData(7L);
        ventas.getKpiContext(7L);

        LocalDateTime hace30d = LocalDate.now(Constants.ZONA_CR).minusDays(30).atStartOfDay();
        LocalDateTime hace7d = LocalDate.now(Constants.ZONA_CR).minusDays(7).atStartOfDay();
        assertThat(rangos).contains(hace30d, hace7d);
        assertThat(rangos).allMatch(p -> p instanceof LocalDateTime);
    }

    @Test
    @DisplayName("La proyección usa precio_oferta solo con la oferta prendida y más barata")
    void proyeccionUsaOfertaSoloSiEstaPrendidaYMasBarata() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        List<String> sqls = new ArrayList<>();
        List<Object[]> args = new ArrayList<>();
        when(jdbc.queryForObject(anyString(), eq(Number.class), any(Object[].class))).thenAnswer(inv -> {
            sqls.add(inv.getArgument(0));
            args.add(inv.getArguments());
            return 0;
        });
        InventoryForecastService forecast = mock(InventoryForecastService.class);
        when(forecast.dashboard(7L)).thenReturn(Map.of());

        AiCopilotProyeccionQueries proyeccion = new AiCopilotProyeccionQueries();
        ReflectionTestUtils.setField(proyeccion, "jdbc", jdbc);
        ReflectionTestUtils.setField(proyeccion, "inventoryForecastService", forecast);

        String datos = proyeccion.getProyeccion(7L);

        String sqlPrecio = sqls.get(0);
        assertThat(sqlPrecio).contains("CASE WHEN en_oferta = TRUE AND precio_oferta > 0 AND precio_oferta < precio_venta");
        assertThat(sqlPrecio).contains("THEN precio_oferta ELSE precio_venta END");
        assertThat(sqlPrecio).doesNotContain("NULLIF");

        // Fallback de ventas de los últimos 30 días: mismos estados cobrados y fecha de Costa Rica
        LocalDateTime hace30d = LocalDate.now(Constants.ZONA_CR).minusDays(30).atStartOfDay();
        String sqlVentas = sqls.get(1);
        assertThat(sqlVentas).contains("estado_pedido IN (" + ESTADOS + ")");
        assertThat(sqlVentas).contains("es_prueba = false");
        assertThat(sqlVentas).doesNotContain("CURRENT_DATE").doesNotContain("NOW()");
        assertThat(args.get(1)).contains(7L, hace30d);
        assertThat(datos).isNotNull();
    }

    @Test
    @DisplayName("Negocio sin ventas: dice que no alcanzan para proyectar y conserva las demás líneas")
    void negocioSinVentas() {
        String texto = AiCopilotProyeccionQueries.formatear(
            0, 4, 8, 2, 3, List.of("Taladro"));

        assertThat(texto).contains("Todavía no hay ventas suficientes para calcular los próximos 30 días.");
        assertThat(texto).doesNotContain("₡0");
        assertThat(texto).contains("Los que más venden (A): 4");
        assertThat(texto).contains("Los de poco movimiento (C): 8");
        assertThat(texto).contains("Reponer ahora: 2 producto(s) — Taladro");
        assertThat(texto).contains("3 sin venta en 60 días");
    }

    private static AiCopilotVentasQueries ventasCon(JdbcTemplate jdbc) {
        AiCopilotVentasQueries ventas = new AiCopilotVentasQueries();
        ReflectionTestUtils.setField(ventas, "jdbc", jdbc);
        AiCopilotStockQueries stock = mock(AiCopilotStockQueries.class);
        when(stock.getProductosSinVentaData(7L)).thenReturn("");
        AiCopilotClientesQueries clientes = mock(AiCopilotClientesQueries.class);
        when(clientes.getClientesPorProductoData(7L)).thenReturn("");
        ReflectionTestUtils.setField(ventas, "stockQueries", stock);
        ReflectionTestUtils.setField(ventas, "clientesQueries", clientes);
        return ventas;
    }
}
