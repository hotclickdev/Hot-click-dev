package com.hotclick.service.telegram;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Los resúmenes de Telegram cuentan todos los estados cobrados (CrmAdminService.ESTADOS_PAGADOS), no solo PAGADO/ENTREGADO. */
@DisplayName("Telegram: resumen de ventas completa")
class TelegramResumenVentasTest {

    private static final String ESTADOS_COBRADOS =
        "('PAGADO','CONFIRMADO','PREPARANDO','EN_PREPARACION','ENVIADO','LISTO_RETIRO','ENTREGADO','COMPLETADO')";

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private TelegramDatosQueryService datos;

    @BeforeEach
    void setUp() {
        datos = new TelegramDatosQueryService();
        ReflectionTestUtils.setField(datos, "jdbc", jdbc);
    }

    private Map<String, Object> filaVentas(Object pedidos, Object ingresos) {
        return Map.of("pedidos", pedidos, "ingresos", ingresos, "utilidad", 500);
    }

    @Test
    @DisplayName("ventas de hoy: la consulta incluye los 8 estados cobrados (preparar no borra la venta)")
    void ventasHoyCuentaEstadosEnPreparacion() {
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(filaVentas(3, 6200));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);

        String mensaje = datos.mensajeVentasHoy(7L);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(jdbc).queryForMap(sql.capture(), any(Object[].class));
        assertThat(sql.getValue()).contains(ESTADOS_COBRADOS);
        assertThat(sql.getValue()).containsPattern("estado_pedido IN [^\n]*es_prueba = false");
        assertThat(mensaje).contains("Ventas confirmadas: *3*").contains("₡" + datosColones(6200));
    }

    @Test
    @DisplayName("finanzas del mes: la consulta incluye los 8 estados y «entregadas» cuenta COMPLETADO")
    void finanzasMesCuentaEstadosEnPreparacion() {
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(filaVentas(5, 9000));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(4);

        String mensaje = datos.mensajeFinanzasMes(7L);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(jdbc).queryForMap(sql.capture(), any(Object[].class));
        assertThat(sql.getValue()).contains(ESTADOS_COBRADOS);
        assertThat(sql.getValue()).containsPattern("estado_pedido IN [^\n]*es_prueba = false");

        ArgumentCaptor<String> sqlEntregadas = ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(jdbc).queryForObject(sqlEntregadas.capture(), eq(Integer.class), any(Object[].class));
        assertThat(sqlEntregadas.getValue()).contains("estado_pedido IN ('ENTREGADO','COMPLETADO')");
        assertThat(mensaje).contains("(4 entregadas)");
    }

    @Test
    @DisplayName("inventario: la lista de stock bajo excluye los personalizados y pide 9 para avisar «y hay más»")
    void stockBajoExcluyePersonalizadosYAvisaSiHayMas() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(10, 1, 2);
        List<Map<String, Object>> bajos = new ArrayList<>();
        for (int i = 1; i <= 9; i++) {
            bajos.add(Map.of("nombre_producto", "Producto " + i, "stock_actual", i));
        }
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(bajos);

        String mensaje = datos.mensajeInventario(7L, true);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        org.mockito.Mockito.verify(jdbc).queryForList(sql.capture(), any(Object[].class));
        assertThat(sql.getValue()).contains("COALESCE(es_personalizado, false) = false");
        assertThat(sql.getValue()).contains("ORDER BY stock_actual ASC, nombre_producto ASC, id_producto ASC LIMIT 9");

        assertThat(mensaje).contains("Producto 8").doesNotContain("Producto 9");
        assertThat(mensaje).contains("y hay más");
    }

    @Test
    @DisplayName("con 8 o menos productos con stock bajo no aparece «y hay más»")
    void ochoProductosSinAvisoDeMas() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(8, 0, 0);
        List<Map<String, Object>> bajos = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            bajos.add(Map.of("nombre_producto", "Producto " + i, "stock_actual", i));
        }
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(bajos);

        assertThat(datos.mensajeInventario(7L, true)).doesNotContain("y hay más");
    }

    @Test
    @DisplayName("«Todo en orden ✅» solo cuando no hay stock bajo NI agotados")
    void todoEnOrdenSoloSinAgotados() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(6, 0, 0);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        assertThat(datos.mensajeInventario(7L, true)).contains("Todo en orden ✅");

        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(6, 0, 3);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        assertThat(datos.mensajeInventario(7L, true)).doesNotContain("Todo en orden ✅");
    }

    @Test
    @DisplayName("colones usa el formato es-CR, no el locale del servidor")
    void colonesConFormatoEsCr() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.US);
            String esperado = "₡" + java.text.NumberFormat.getNumberInstance(Locale.forLanguageTag("es-CR")).format(1234567);
            assertThat(datos.colones(1234567L))
                .isEqualTo(esperado)
                .isNotEqualTo("₡1,234,567");
            assertThat(datos.colones(null)).isEqualTo("₡0");
        } finally {
            Locale.setDefault(original);
        }
    }

    private String datosColones(int valor) {
        return java.text.NumberFormat.getNumberInstance(Locale.forLanguageTag("es-CR")).format(valor);
    }
}
