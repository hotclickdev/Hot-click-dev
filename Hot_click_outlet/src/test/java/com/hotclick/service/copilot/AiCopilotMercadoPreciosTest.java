package com.hotclick.service.copilot;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("El asistente compara el precio que se cobra de verdad")
class AiCopilotMercadoPreciosTest {

    private JdbcTemplate jdbc;
    private AiCopilotMercadoQueries queries;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        queries = new AiCopilotMercadoQueries();
        ReflectionTestUtils.setField(queries, "jdbc", jdbc);
    }

    private List<String> stubs(List<Map<String, Object>> propios,
                               List<Map<String, Object>> publicos,
                               List<Map<String, Object>> similares) {
        List<String> sqls = new ArrayList<>();
        when(jdbc.queryForList(contains("p.stock_actual DESC"), any(Object.class)))
            .thenAnswer(inv -> { sqls.add(inv.getArgument(0)); return propios; });
        when(jdbc.queryForList(contains("c.nombre_categoria = ?"), any(Object.class), any(Object.class)))
            .thenAnswer(inv -> { sqls.add(inv.getArgument(0)); return publicos; });
        when(jdbc.queryForList(contains("ILIKE"), any(Object.class), any(Object.class)))
            .thenAnswer(inv -> { sqls.add(inv.getArgument(0)); return similares; });
        return sqls;
    }

    private List<Map<String, Object>> propios(Object nombre, Object precio, Object categoria) {
        return List.of(Map.of("nombre_producto", nombre, "precio", precio, "nombre_categoria", categoria));
    }

    private List<Map<String, Object>> publicos(int cantidad, int precio) {
        List<Map<String, Object>> filas = new ArrayList<>();
        for (int i = 0; i < cantidad; i++) filas.add(Map.of("precio", precio));
        return filas;
    }

    @Test
    @DisplayName("Cinco públicos iguales al propio dan «cerca del típico», no «más barato»")
    void igualesCercaDelTipico() {
        stubs(propios("Mesa plegable", 5000, "Herramientas"), publicos(5, 5000), List.of());

        String salida = queries.compararCatalogoPublico(1L);

        assertThat(salida).contains("Estás cerca del típico de Herramientas").contains("₡5.000");
        assertThat(salida).doesNotContain("más barato").doesNotContain("más caro");
    }

    @Test
    @DisplayName("Las tres consultas usan la regla de precio efectivo y dejan fuera los «a cotizar»")
    void precioEfectivoYsinCotizaciones() {
        List<String> sqls = stubs(propios("Mesa plegable", 5000, "Herramientas"), publicos(5, 5000), List.of());
        queries.compararCatalogoPublico(1L);

        assertThat(sqls).hasSize(3);
        sqls.forEach(sql -> {
            assertThat(sql).contains("en_oferta = TRUE", "p.precio_oferta > 0", "p.precio_oferta < p.precio_venta");
            assertThat(sql).doesNotContain("NULLIF(p.precio_oferta");
            assertThat(sql).contains("COALESCE(p.es_personalizado, FALSE) = TRUE", "COALESCE(p.modo_precio_personalizado, '')");
        });
        assertThat(sqls.get(0)).contains("ORDER BY p.stock_actual DESC, p.id_producto");
        assertThat(sqls.get(1)).contains("ORDER BY p.id_producto LIMIT 80");
        assertThat(sqls.get(2)).contains("ORDER BY p.id_producto LIMIT 1").doesNotContain("LIMIT 2");
    }

    @Test
    @DisplayName("Con dos precios públicos no hay típico y no se lee «más barato»")
    void dosPreciosNoDanTipico() {
        stubs(propios("Mesa plegable", 1000, "Herramientas"), publicos(2, 5000), List.of());

        String salida = queries.compararCatalogoPublico(1L);

        assertThat(salida).contains("No hay suficientes precios públicos")
            .doesNotContain("más barato").doesNotContain("más caro");
    }

    @Test
    @DisplayName("Nombre «__» busca por el token de reemplazo, no por el comodín; «__ abc» busca «abc»")
    void nombreConGuionesBajos() {
        assertThat(AiCopilotMercadoQueries.tokenBusqueda("__")).isEqualTo("producto");
        assertThat(AiCopilotMercadoQueries.tokenBusqueda("%__%")).isEqualTo("producto");
        assertThat(AiCopilotMercadoQueries.tokenBusqueda("__ abc")).isEqualTo("abc");

        stubs(propios("__", 5000, "Herramientas"), publicos(5, 5000), List.of());
        when(jdbc.queryForList(contains("ILIKE"), any(Object.class), eq("%producto%")))
            .thenReturn(List.of(Map.of("nombre_producto", "Mesa infantil", "precio", 5000)));

        String salida = queries.compararCatalogoPublico(1L);

        assertThat(salida).contains("Mesa infantil");
    }

    @Test
    @DisplayName("Con ningún token limpio de 4+ letras, el fallback toma el primer token no vacío")
    void tokenCortoTrasComodines() {
        stubs(propios("__ abc", 5000, "Herramientas"), publicos(5, 5000), List.of());
        when(jdbc.queryForList(contains("ILIKE"), any(Object.class), eq("%abc%")))
            .thenReturn(List.of(Map.of("nombre_producto", "Banco abc", "precio", 5000)));

        String salida = queries.compararCatalogoPublico(1L);

        assertThat(salida).contains("Banco abc");
    }
}
