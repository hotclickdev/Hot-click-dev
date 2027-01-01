package com.hotclick.service.copilot;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Catálogo del copiloto: total real y ofertas vigentes")
class AiCopilotCatalogoQueriesTest {

    private static Map<String, Object> fila(String nombre, int precioVenta, Integer precioOferta,
                                            boolean enOferta, int stock) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("nombre_producto", nombre);
        p.put("descripcion_corta", null);
        p.put("precio_venta", precioVenta);
        p.put("precio_oferta", precioOferta);
        p.put("en_oferta", enOferta);
        p.put("stock_actual", stock);
        p.put("tags", null);
        return p;
    }

    @Test
    @DisplayName("Con 0 productos responde una frase clara, sin lista")
    void ceroProductos() {
        String texto = AiCopilotCatalogoQueries.formatear(0, List.of());
        assertThat(texto).contains("No tenés productos");
        assertThat(texto).doesNotContain("  -");
    }

    @Test
    @DisplayName("Con 3 productos muestra solo el total")
    void tresProductos() {
        var prods = List.of(fila("A", 5000, null, false, 2),
                            fila("B", 6000, null, false, 1),
                            fila("C", 7000, null, false, 5));
        String texto = AiCopilotCatalogoQueries.formatear(3, prods);
        assertThat(texto).contains("(3 productos)");
        assertThat(texto).doesNotContain("más recientes");
        assertThat(texto).contains("A");
    }

    @Test
    @DisplayName("Con 45 productos dice el total y que muestra los 20 más recientes")
    void cuarentaYCincoProductos() {
        var prods = new ArrayList<Map<String, Object>>();
        for (int i = 1; i <= 20; i++) prods.add(fila("P" + i, 1000, null, false, 3));
        String texto = AiCopilotCatalogoQueries.formatear(45, prods);
        assertThat(texto).contains("45 productos en total");
        assertThat(texto).contains("se muestran los 20 más recientes");
        assertThat(texto).contains("P1");
    }

    @Test
    @DisplayName("Oferta vigente se muestra, la apagada o inválida no")
    void ofertas() {
        var prods = List.of(
            fila("Vigente", 10000, 8000, true, 1),
            fila("Apagada", 10000, 5000, false, 1),
            fila("EnCero", 10000, 0, true, 1),
            fila("MasCara", 10000, 12000, true, 1));
        String texto = AiCopilotCatalogoQueries.formatear(4, prods);
        assertThat(texto).contains("Vigente — ₡10.000 (oferta: ₡8.000)");
        assertThat(texto).doesNotContain("Apagada — ₡10.000 (oferta");
        assertThat(texto).doesNotContain("EnCero — ₡10.000 (oferta");
        assertThat(texto).doesNotContain("MasCara — ₡10.000 (oferta");
        assertThat(texto).contains("Apagada — ₡10.000");
    }

    @Test
    @DisplayName("Las dos consultas reciben el mismo negocio")
    void mismoNegocioEnAmbasConsultas() {
        var jdbc = mock(org.springframework.jdbc.core.JdbcTemplate.class);
        var q = new AiCopilotCatalogoQueries();
        org.springframework.test.util.ReflectionTestUtils.setField(q, "jdbc", jdbc);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(7L))).thenReturn(2);
        when(jdbc.queryForList(anyString(), eq(7L))).thenReturn(List.of(fila("A", 1000, null, false, 1)));

        q.getCatalogoData(7L);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForObject(sql.capture(), eq(Integer.class), eq(7L));
        verify(jdbc).queryForList(sql.capture(), eq(7L));
        verify(jdbc, times(1)).queryForList(anyString(), eq(7L));
        assertThat(sql.getAllValues().get(0)).contains("COUNT(*)").contains("fk_id_empresa = ?");
        assertThat(sql.getAllValues().get(1)).contains("LIMIT 20").contains("en_oferta")
            .contains("WHERE fk_id_empresa = ?");
        assertThat(sql.getAllValues().get(0)).contains("visible_catalogo = TRUE AND vendido = FALSE AND stock_actual > 0");
    }
}
