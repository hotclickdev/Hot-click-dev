package com.hotclick.service.copilot;

import com.hotclick.service.InventoryForecastService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Datos de inventario del Copilot sin nulos ni personalizados")
@ExtendWith(MockitoExtension.class)
class AiCopilotStockQueriesTest {

    private static final long EMPRESA = 7L;

    @Mock private JdbcTemplate jdbc;
    @Mock private InventoryForecastService inventoryForecastService;

    @InjectMocks private AiCopilotStockQueries queries;

    private static Map<String, Object> producto(Object nombre, Object stock, Object minimo,
                                                Object precio, Object oferta) {
        Map<String, Object> p = new java.util.HashMap<>();
        p.put("nombre_producto", nombre);
        p.put("stock_actual", stock);
        p.put("stock_minimo", minimo);
        p.put("precio_venta", precio);
        p.put("precio_oferta", oferta);
        return p;
    }

    @Test
    @DisplayName("Con el catálogo vacío el texto no contiene null")
    void catalogoVacio() {
        when(jdbc.queryForList(anyString(), anyLong())).thenReturn(List.of());
        when(jdbc.queryForMap(anyString(), anyLong()))
            .thenReturn(Map.of("total", 0L, "unidades", 0L));

        String texto = queries.getInventarioData(EMPRESA);

        assertThat(texto).contains("Catálogo activo: 0 productos / 0 unidades en stock");
        assertThat(texto).contains("No hay productos con stock crítico.");
        assertThat(texto).doesNotContain("null");
    }

    @Test
    @DisplayName("Muestra el stock_minimo tal como lo devuelve la consulta (el COALESCE ocurre en SQL)")
    void minimoSeMuestraTalComoLoDevuelveLaConsulta() {
        when(jdbc.queryForList(anyString(), anyLong()))
            .thenReturn(List.of(producto("Llave", 2, 3, 5000, null)));
        when(jdbc.queryForMap(anyString(), anyLong()))
            .thenReturn(Map.of("total", 1L, "unidades", 2L));

        String texto = queries.getInventarioData(EMPRESA);

        assertThat(texto).contains("(mínimo: 3)");
        assertThat(texto).doesNotContain("null");
    }

    @Test
    @DisplayName("Con oferta válida muestra los dos precios con separador de miles es-CR")
    void conOfertaValida() {
        when(jdbc.queryForList(anyString(), anyLong()))
            .thenReturn(List.of(producto("Taladro", 2, 3, 12500, 10000)));
        when(jdbc.queryForMap(anyString(), anyLong()))
            .thenReturn(Map.of("total", 1L, "unidades", 2L));

        String texto = queries.getInventarioData(EMPRESA);

        assertThat(texto).contains("₡12\u00A0500");
        assertThat(texto).contains("₡10\u00A0000");
        assertThat(texto).doesNotContain("null");
    }

    @Test
    @DisplayName("Oferta nula, cero o mayor al precio no se muestra")
    void ofertaInvalidaNoSeMuestra() {
        when(jdbc.queryForList(anyString(), anyLong())).thenReturn(List.of(
            producto("Martillo", 2, 3, 8000, null),
            producto("Pintura", 1, 3, 9000, 0),
            producto("Broca", 1, 3, 4000, 5000)));
        when(jdbc.queryForMap(anyString(), anyLong()))
            .thenReturn(Map.of("total", 3L, "unidades", 4L));

        String texto = queries.getInventarioData(EMPRESA);

        assertThat(texto).contains("₡8\u00A0000");
        assertThat(texto).contains("₡9\u00A0000");
        assertThat(texto).contains("₡4\u00A0000");
        assertThat(texto).doesNotContain("oferta");
        assertThat(texto).doesNotContain("null");
    }

    @Test
    @DisplayName("Producto sin ventas registradas no dice «nunca registrada»")
    void sinVentasRegistradas() {
        Map<String, Object> sinFecha = new java.util.HashMap<>();
        sinFecha.put("id_producto", 1L);
        sinFecha.put("nombre_producto", "Tornillo");
        sinFecha.put("stock_actual", 9);
        sinFecha.put("fecha_ultima_venta", null);
        when(inventoryForecastService.productosLentosMovimiento(EMPRESA)).thenReturn(List.of(sinFecha));
        when(inventoryForecastService.productosEnRiesgo(EMPRESA)).thenReturn(List.of());

        String sinVenta = queries.getProductosSinVentaData(EMPRESA);
        String recomendaciones = queries.getRecomendacionesData(EMPRESA);

        assertThat(sinVenta).contains("Tornillo: stock 9, sin ventas registradas");
        assertThat(recomendaciones).contains("sin ventas registradas");
        assertThat(sinVenta).doesNotContain("nunca registrada");
        assertThat(recomendaciones).doesNotContain("nunca registrada");
        assertThat(sinVenta).doesNotContain("null");
    }

    @Test
    @DisplayName("Producto con ventas conserva la frase con días")
    void conVentasConservaDias() {
        when(inventoryForecastService.productosLentosMovimiento(EMPRESA)).thenReturn(List.of(
            Map.of("id_producto", 1L, "nombre_producto", "Pegamento", "stock_actual", 6,
                "fecha_ultima_venta", java.sql.Timestamp.valueOf("2026-01-01 10:00:00"))));

        String sinVenta = queries.getProductosSinVentaData(EMPRESA);

        assertThat(sinVenta).contains("Pegamento: stock 6, última venta hace ");
        assertThat(sinVenta).contains(" días");
    }

    @Test
    @DisplayName("Con 10 críticos no avisa que hay más; con 11 muestra 10 y avisa")
    void criticosDiezYOonce() {
        List<Map<String, Object>> diez = new java.util.ArrayList<>();
        for (int i = 1; i <= 10; i++) diez.add(producto("P" + i, 1, 3, 1000, null));
        when(jdbc.queryForList(anyString(), anyLong())).thenReturn(diez);
        when(jdbc.queryForMap(anyString(), anyLong()))
            .thenReturn(Map.of("total", 10L, "unidades", 10L));

        String textoDiez = queries.getInventarioData(EMPRESA);

        assertThat(textoDiez).contains("P10");
        assertThat(textoDiez).doesNotContain("Y hay más");

        List<Map<String, Object>> once = new java.util.ArrayList<>(diez);
        once.add(producto("P11", 1, 3, 1000, null));
        when(jdbc.queryForList(anyString(), anyLong())).thenReturn(once);
        when(jdbc.queryForMap(anyString(), anyLong()))
            .thenReturn(Map.of("total", 11L, "unidades", 11L));

        String textoOnce = queries.getInventarioData(EMPRESA);

        assertThat(textoOnce).contains("P10");
        assertThat(textoOnce).doesNotContain("P11");
        assertThat(textoOnce).contains("Y hay más");
        assertThat(textoOnce).doesNotContain("null");
    }

    @Test
    @DisplayName("La consulta de stock crítico excluye productos personalizados")
    void stockCriticoExcluyePersonalizados() {
        when(jdbc.queryForList(anyString(), anyLong())).thenReturn(List.of());
        when(jdbc.queryForMap(anyString(), anyLong()))
            .thenReturn(Map.of("total", 0L, "unidades", 0L));

        queries.getInventarioData(EMPRESA);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(sql.capture(), anyLong());
        assertThat(sql.getValue()).contains("COALESCE(es_personalizado, false) = false");
        assertThat(sql.getValue()).contains("COALESCE(stock_minimo, 3)");
        assertThat(sql.getValue()).doesNotContain("es_personalizado = false");
    }

    @Test
    @DisplayName("Reponer más accionable excluye personalizados y mantiene es_prueba = false")
    void reponerMasExcluyePersonalizados() {
        when(jdbc.queryForList(anyString(), anyLong(), any(java.time.LocalDateTime.class))).thenReturn(List.of(
            Map.of("id_producto", 1L, "nombre_producto", "Tinta", "stock_actual", 2,
                "stock_minimo", 5, "uds", 12L)));

        List<Map<String, Object>> reponer = queries.getReponerMasAccionable(EMPRESA);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(sql.capture(), anyLong(), any(java.time.LocalDateTime.class));
        assertThat(sql.getValue()).contains("COALESCE(p.es_personalizado, false) = false");
        assertThat(sql.getValue()).contains("ped.es_prueba = false");
        assertThat(reponer).hasSize(1);
        assertThat(reponer.get(0)).containsEntry("nombre", "Tinta").containsEntry("udsVendidas", 12L);
    }
}
