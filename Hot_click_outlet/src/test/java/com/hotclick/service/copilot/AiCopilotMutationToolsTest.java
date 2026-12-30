package com.hotclick.service.copilot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.AccionPropuestaTelegram;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Copilot mutación: coincidencia exacta y datos de cantidad/porcentaje/precio válidos")
class AiCopilotMutationToolsTest {

    private static final Long EMPRESA = 7L;

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final AiCopilotMutationTools tools = new AiCopilotMutationTools();
    private final AccionPropuestaTelegram[] holder = new AccionPropuestaTelegram[1];

    AiCopilotMutationToolsTest() {
        ReflectionTestUtils.setField(tools, "jdbc", jdbc);
    }

    @SafeVarargs
    private final void filas(Map<String, Object>... filas) {
        when(jdbc.queryForList(anyString(), anyLong(), anyString(), anyString(), anyString(), anyString(), anyInt()))
            .thenReturn(List.of(filas));
    }

    private static Map<String, Object> producto(long id, String nombre) {
        return Map.of("id_producto", id, "nombre_producto", nombre);
    }

    private static Map<String, Object> pedido(long id, String numero, String estado) {
        return Map.of("id_pedido", id, "numero_pedido", numero, "estado_pedido", estado);
    }

    private JsonNode args(String json) {
        try {
            return new ObjectMapper().readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("«Camisa» con «Camisa» y «Camisa azul»: elige la exacta y genera la propuesta de Camisa")
    void exactaUnicaGana() throws Exception {
        filas(producto(5L, "Camisa azul"), producto(9L, "Camisa"));

        var lista = tools.buscarProductos(EMPRESA, "Camisa");

        assertThat(lista).hasSize(1);
        assertThat(lista.get(0).id()).isEqualTo(9L);
        assertThat(lista.get(0).nombre()).isEqualTo("Camisa");

        String r = tools.proponerAjustarStock(EMPRESA, args("{\"producto\":\"Camisa\",\"cantidadReal\":10}"), holder);
        assertThat(holder[0]).isNotNull();
        assertThat(holder[0].tipo()).isEqualTo(AccionPropuestaTelegram.STOCK_AJUSTE);
        assertThat(holder[0].entidadId()).isEqualTo(9L);
        assertThat(holder[0].resumen()).contains("de Camisa a 10 unidades");
        assertThat(r).isEqualTo("Propuesta generada. Decile al usuario en una frase corta que confirme con los botones — no repitas el resumen en texto ni digas que ya se aplicó.");
    }

    @Test
    @DisplayName("Dos exactas: sigue preguntando, exactas primero y con id solo en las repetidas")
    void dosExactasSiguePreguntando() throws Exception {
        filas(producto(9L, "Camisa"), producto(1L, "Camisa azul"), producto(5L, "Camisa"));

        var lista = tools.buscarProductos(EMPRESA, "Camisa");
        assertThat(lista).extracting(AiCopilotMutationTools.ProductoCandidato::id)
            .containsExactly(9L, 5L, 1L);

        String r = tools.proponerAjustarStock(EMPRESA, args("{\"producto\":\"Camisa\",\"cantidadReal\":3}"), holder);
        assertThat(r).contains("Camisa (9), Camisa (5), Camisa azul");
        assertThat(holder[0]).isNull();
    }

    @Test
    @DisplayName("Sin exacta: conserva la lista y el orden de hoy, sin ids")
    void sinExactaConservaOrden() throws Exception {
        filas(producto(1L, "Camiseta roja"), producto(2L, "Camisón"));

        var lista = tools.buscarProductos(EMPRESA, "camis");
        assertThat(lista).extracting(AiCopilotMutationTools.ProductoCandidato::id).containsExactly(1L, 2L);

        String r = tools.proponerAjustarStock(EMPRESA, args("{\"producto\":\"camis\",\"cantidadReal\":3}"), holder);
        assertThat(r).contains("Camiseta roja, Camisón").doesNotContain("(");
        assertThat(holder[0]).isNull();
    }

    @Test
    @DisplayName("Número de pedido que es inicio de otro: gana el exacto")
    void numeroPedidoInicioDeOtroEligeExacto() throws Exception {
        filas(pedido(3L, "123", "PENDIENTE"), pedido(4L, "1234", "PENDIENTE"));

        var lista = tools.buscarPedidos(EMPRESA, "123");
        assertThat(lista).hasSize(1);
        assertThat(lista.get(0).numeroPedido()).isEqualTo("123");

        String r = tools.proponerAsignarGuia(EMPRESA, args("{\"numeroPedido\":\"123\",\"numeroGuia\":\"G-1\"}"), holder);
        assertThat(holder[0]).isNotNull();
        assertThat(holder[0].entidadId()).isEqualTo(3L);
        assertThat(holder[0].resumen()).contains("guía G-1 al pedido 123");
        assertThat(r).contains("Propuesta generada");
    }

    @Test
    @DisplayName("Coincidencia exacta por id: gana aunque el nombre se repita")
    void idExactoGana() {
        filas(producto(12L, "Camisa azul"), producto(7L, "Camisa azul"));

        var lista = tools.buscarProductos(EMPRESA, "7");
        assertThat(lista).hasSize(1);
        assertThat(lista.get(0).id()).isEqualTo(7L);
    }

    @Test
    @DisplayName("Consulta con solo comodines: lista vacía y sin consultar la base")
    void soloComodinesSinConsulta() {
        assertThat(tools.buscarProductos(EMPRESA, "%_")).isEmpty();
        assertThat(tools.buscarPedidos(EMPRESA, "%%")).isEmpty();
        verifyNoInteractions(jdbc);
    }

    @Test
    @DisplayName("Cantidad «3.7»: mensaje de datos inválidos y sin propuesta")
    void cantidadDecimalRechazada() throws Exception {
        String r = tools.proponerAjustarStock(EMPRESA, args("{\"producto\":\"Camisa\",\"cantidadReal\":\"3.7\"}"), holder);
        assertThat(r).isEqualTo("Faltan datos válidos — pedile al usuario el producto y la cantidad exacta (no puede ser negativa).");
        assertThat(holder[0]).isNull();
        verifyNoInteractions(jdbc);
    }

    @Test
    @DisplayName("Cantidad «5 cajas»: mensaje de datos inválidos y sin propuesta")
    void cantidadTextoInvalida() throws Exception {
        String r = tools.proponerAjustarStock(EMPRESA, args("{\"producto\":\"Camisa\",\"cantidadReal\":\"5 cajas\"}"), holder);
        assertThat(r).isEqualTo("Faltan datos válidos — pedile al usuario el producto y la cantidad exacta (no puede ser negativa).");
        assertThat(holder[0]).isNull();
        verifyNoInteractions(jdbc);
    }

    @Test
    @DisplayName("Cantidad como texto con solo cifras: sí se acepta")
    void cantidadTextoConCifrasOk() throws Exception {
        filas(producto(9L, "Camisa"));
        tools.proponerAjustarStock(EMPRESA, args("{\"producto\":\"Camisa\",\"cantidadReal\":\"10\"}"), holder);
        assertThat(holder[0]).isNotNull();
        assertThat(holder[0].params().get("cantidadReal")).isEqualTo(10);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 100})
    @DisplayName("Porcentaje fuera de 1..99: mensaje y sin propuesta")
    void porcentajeFueraDeRango(int pct) throws Exception {
        filas(producto(9L, "Camisa"));
        String r = tools.proponerAplicarOferta(EMPRESA,
            args("{\"producto\":\"Camisa\",\"porcentajeDescuento\":" + pct + "}"), holder);
        assertThat(r).isEqualTo("El porcentaje de descuento debe estar entre 1 y 99 — pedile al usuario un valor válido.");
        assertThat(holder[0]).isNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 99})
    @DisplayName("Porcentaje 1 y 99: propuesta generada")
    void porcentajeEnRangoOk(int pct) throws Exception {
        filas(producto(9L, "Camisa"));
        String r = tools.proponerAplicarOferta(EMPRESA,
            args("{\"producto\":\"Camisa\",\"porcentajeDescuento\":" + pct + "}"), holder);
        assertThat(r).contains("Propuesta generada");
        assertThat(holder[0]).isNotNull();
        assertThat(holder[0].params().get("porcentajeDescuento")).isEqualTo(pct);
        assertThat(holder[0].resumen()).contains(pct + "% de descuento");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -5})
    @DisplayName("Precio de oferta 0 o negativo: mensaje y sin propuesta")
    void precioInvalido(int precio) throws Exception {
        filas(producto(9L, "Camisa"));
        String r = tools.proponerAplicarOferta(EMPRESA,
            args("{\"producto\":\"Camisa\",\"precioOferta\":" + precio + "}"), holder);
        assertThat(r).isEqualTo("El precio de oferta debe ser mayor que 0 — pedile al usuario un valor válido.");
        assertThat(holder[0]).isNull();
    }

    @Test
    @DisplayName("Porcentaje y precio juntos: pide elegir uno")
    void porcentajeYPrecioJuntosPideElegir() throws Exception {
        String r = tools.proponerAplicarOferta(EMPRESA,
            args("{\"producto\":\"Camisa\",\"porcentajeDescuento\":10,\"precioOferta\":5000}"), holder);
        assertThat(r).isEqualTo("Llegaron el porcentaje y el precio juntos — pedile al usuario que elija uno de los dos.");
        assertThat(holder[0]).isNull();
        verifyNoInteractions(jdbc);
    }

    @Test
    @DisplayName("Porcentaje en blanco con precio válido: genera propuesta con el precio")
    void porcentajeEnBlancoConPrecioValido() throws Exception {
        filas(producto(9L, "Camisa"));
        String r = tools.proponerAplicarOferta(EMPRESA,
            args("{\"producto\":\"Camisa\",\"porcentajeDescuento\":\"\",\"precioOferta\":6200}"), holder);
        assertThat(r).contains("Propuesta generada");
        assertThat(holder[0]).isNotNull();
        assertThat(holder[0].params().get("precioOferta")).isEqualTo(6200);
        assertThat(holder[0].params()).doesNotContainKey("porcentajeDescuento");
    }

    @Test
    @DisplayName("Precio en blanco con porcentaje válido: genera propuesta con el porcentaje")
    void precioEnBlancoConPorcentajeValido() throws Exception {
        filas(producto(9L, "Camisa"));
        String r = tools.proponerAplicarOferta(EMPRESA,
            args("{\"producto\":\"Camisa\",\"porcentajeDescuento\":10,\"precioOferta\":\"\"}"), holder);
        assertThat(r).contains("Propuesta generada");
        assertThat(holder[0]).isNotNull();
        assertThat(holder[0].params().get("porcentajeDescuento")).isEqualTo(10);
        assertThat(holder[0].params()).doesNotContainKey("precioOferta");
    }

    @Test
    @DisplayName("Las consultas acotan en SQL y ordenan los exactos primero")
    void sqlAcotaYOrdenaExactosPrimero() {
        filas();
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);

        tools.buscarProductos(EMPRESA, "Camisa");
        tools.buscarPedidos(EMPRESA, "123");

        verify(jdbc, org.mockito.Mockito.times(2))
            .queryForList(sql.capture(), anyLong(), anyString(), anyString(), anyString(), anyString(), anyInt());
        assertThat(sql.getAllValues()).allSatisfy(s -> assertThat(s)
            .contains("CASE WHEN LOWER(TRIM(")
            .contains("THEN 0 ELSE 1 END")
            .contains("LIMIT ?"));
    }

    @Test
    @DisplayName("Resumen del precio con miles: ₡6.200")
    void precioEnResumenConMiles() throws Exception {
        filas(producto(9L, "Camisa"));
        tools.proponerAplicarOferta(EMPRESA, args("{\"producto\":\"Camisa\",\"precioOferta\":6200}"), holder);
        assertThat(holder[0]).isNotNull();
        assertThat(holder[0].resumen()).contains("precio de oferta ₡6.200");
    }
}
