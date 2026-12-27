package com.hotclick.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P7-01: el comprador recibe su pedido sin costo, margen ni notas internas del vendedor u operador;
 * dueño/ADMIN los ven. La prueba serializa la respuesta como la vería el comprador y falla si aparece
 * cualquier campo interno, ya sea por nombre, por valor o por un campo nuevo con nombre de costo/margen.
 */
@DisplayName("[SEGURIDAD] Pedido del comprador: sin costos, márgenes ni notas internas")
class PedidoCostoCompradorTest {

    /** Valores centinela únicos: si alguno aparece en el JSON del comprador, algo interno se filtró (aunque cambie el nombre). */
    private static final String NOTA_INTERNA = "NOTA-INTERNA-OPERADOR-7731";
    private static final String MARGEN = "41.37";
    private static final String PROVEEDOR = "PROVEEDOR-SECRETO-5520";
    private static final String LINK_COMPRA = "https://proveedor.example/compra-secreta-8842";

    private static final Set<String> PEDIDO_INTERNOS = Set.of(
        "costoTotalProductos", "utilidadBruta", "margenGananciaPedido", "resolucionNota");
    private static final Set<String> ITEM_INTERNOS = Set.of("costoUnitarioMomento", "utilidadItem");
    /** Marcas operativas: cuándo se movió el stock, canal, pedido de prueba, estado de la factura y tarifa de zona del negocio. */
    private static final Set<String> PEDIDO_OPERATIVOS = Set.of(
        "stockDescontadoEn", "stockReservadoEn", "stockRepuestoEn", "origen", "esPrueba",
        "facturaGenerada", "facturaEnviadaWhatsapp", "envioZona", "envioMontoZona");
    /** Lo que las pantallas del comprador sí leen del pedido: no se puede ocultar sin romperlas. */
    private static final Set<String> PEDIDO_QUE_EL_COMPRADOR_USA = Set.of(
        "id", "numeroPedido", "grupoPago", "notificaciones", "estadoPedido", "totalPedido", "subtotal", "costoEnvio",
        "numeroGuia", "urlTracking", "metodoPago", "metodoEnvio", "resolucionOperador", "items");
    private static final java.time.LocalDateTime MOMENTO = java.time.LocalDateTime.of(2026, 12, 1, 10, 30);
    private static final Set<String> PRODUCTO_INTERNOS = Set.of(
        "precioCompra", "margenGanancia", "roiPorcentaje", "costoAlmacenaje", "linkAmazon", "proveedorPrincipal",
        "clasificacionAbc", "demandaDiariaAvg", "tiempoReordenDias", "stockMinimo", "stockMaximo",
        "fechaUltimaCompra", "fechaUltimaVenta", "numeroLocal", "sku");

    /** Nombres que suenan a costo interno; los únicos que el comprador puede ver están aquí, a propósito. */
    private static final Pattern SUENA_A_INTERNO = Pattern.compile("(?i)costo|margen|utilidad|comision|roiPorcentaje|ganancia|proveedor|interna");
    private static final Set<String> PUBLICOS_CON_NOMBRE_DE_COSTO = Set.of("costoEnvio", "costoEnvioEstimado");

    private static Pedido pedidoCompleto() {
        Pedido p = new Pedido();
        p.setNumeroPedido("P701");
        p.setTotalPedido(10_000);
        p.setCostoTotalProductos(4_000);
        p.setUtilidadBruta(6_000);
        p.setMargenGananciaPedido(new BigDecimal(MARGEN));
        p.setResolucionOperador("REEMBOLSO");
        p.setResolucionNota(NOTA_INTERNA);
        p.setStockReservadoEn(MOMENTO);
        p.setStockDescontadoEn(MOMENTO);
        p.setStockRepuestoEn(MOMENTO);
        p.setOrigen("POS");
        p.setEsPrueba(true);
        p.setFacturaGenerada(true);
        p.setFacturaEnviadaWhatsapp(true);
        p.setEnvioZona("GAM");
        p.setEnvioMontoZona(5_500);
        p.setGrupoPago("GRP-701");
        p.setNumeroGuia("GUIA-701");
        p.setUrlTracking("https://correos.example/seguimiento/701");
        p.setEstadoPedido("ENVIADO");
        p.setCostoEnvio(2_500);
        Producto prod = new Producto();
        prod.setNombreProducto("Lámpara");
        prod.setPrecioVenta(10_000);
        prod.setPrecioCompra(4_000);
        prod.setMargenGanancia(new BigDecimal("60.00"));
        prod.setRoiPorcentaje(new BigDecimal("150.00"));
        prod.setCostoAlmacenaje(300);
        prod.setProveedorPrincipal(PROVEEDOR);
        prod.setLinkAmazon(LINK_COMPRA);
        prod.setStockMinimo(5);
        prod.setSku("SKU-INTERNO-9");
        PedidoItem it = new PedidoItem();
        it.setPedido(p);
        it.setProducto(prod);
        it.setCostoUnitarioMomento(4_000);
        it.setUtilidadItem(6_000);
        p.setItems(new ArrayList<>(List.of(it)));
        return p;
    }

    private static String serializarTexto(boolean puedeVer) throws Exception {
        SimpleModule m = new SimpleModule("p701");
        m.setSerializerModifier(new CamposInternosSerializerModifier(id -> puedeVer));
        JsonMapper mapper = JsonMapper.builder().addModule(new JavaTimeModule()).addModule(m)
            .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS).build();
        return mapper.writeValueAsString(pedidoCompleto());
    }

    private static JsonNode serializar(boolean puedeVer) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(serializarTexto(puedeVer));
    }

    private static Set<String> campos(JsonNode nodo) {
        Set<String> nombres = new TreeSet<>();
        nodo.fieldNames().forEachRemaining(nombres::add);
        return nombres;
    }

    @Test
    void compradorNoVeCostoNiMargen() throws Exception {
        JsonNode json = serializar(false);
        assertThat(json.has("costoTotalProductos")).isFalse();
        assertThat(json.has("utilidadBruta")).isFalse();
        assertThat(json.has("margenGananciaPedido")).isFalse();
        assertThat(json.get("items").get(0).has("costoUnitarioMomento")).isFalse();
        assertThat(json.get("items").get(0).has("utilidadItem")).isFalse();
        assertThat(json.get("totalPedido").asInt()).isEqualTo(10_000);
    }

    @Test
    @DisplayName("Comprador: ningún campo interno del pedido, de sus líneas ni del producto aparece por nombre")
    void compradorNoVeNingunCampoInterno() throws Exception {
        JsonNode json = serializar(false);
        JsonNode item = json.get("items").get(0);
        JsonNode producto = item.get("producto");

        assertThat(campos(json)).doesNotContainAnyElementsOf(PEDIDO_INTERNOS);
        assertThat(campos(item)).doesNotContainAnyElementsOf(ITEM_INTERNOS);
        assertThat(campos(producto)).doesNotContainAnyElementsOf(PRODUCTO_INTERNOS);
        // Lo que el comprador sí necesita sigue ahí.
        assertThat(json.get("totalPedido").asInt()).isEqualTo(10_000);
        assertThat(json.get("resolucionOperador").asText()).isEqualTo("REEMBOLSO");
        assertThat(producto.get("precioVenta").asInt()).isEqualTo(10_000);
    }

    @Test
    @DisplayName("Comprador: sin marcas operativas (stock, canal, prueba, factura, zona), pero con lo que sus pantallas usan")
    void compradorNoVeMarcasOperativasPeroSiLoQueUsa() throws Exception {
        JsonNode json = serializar(false);

        assertThat(campos(json)).doesNotContainAnyElementsOf(PEDIDO_OPERATIVOS);
        assertThat(campos(json)).containsAll(PEDIDO_QUE_EL_COMPRADOR_USA);
        assertThat(json.get("grupoPago").asText()).isEqualTo("GRP-701");
        assertThat(json.get("numeroGuia").asText()).isEqualTo("GUIA-701");
    }

    @Test
    @DisplayName("Dueño o ADMIN: ven todas las marcas operativas del pedido")
    void duenoVeMarcasOperativas() throws Exception {
        JsonNode json = serializar(true);

        assertThat(campos(json)).containsAll(PEDIDO_OPERATIVOS);
        assertThat(json.get("origen").asText()).isEqualTo("POS");
        assertThat(json.get("esPrueba").asBoolean()).isTrue();
        assertThat(json.get("envioMontoZona").asInt()).isEqualTo(5_500);
        assertThat(json.get("stockDescontadoEn").isNull()).isFalse();
    }

    @Test
    @DisplayName("Comprador: ningún valor interno aparece en el JSON, aunque el campo cambie de nombre")
    void compradorNoVeValoresInternos() throws Exception {
        String json = serializarTexto(false);
        assertThat(json).doesNotContain(NOTA_INTERNA, MARGEN, PROVEEDOR, LINK_COMPRA, "SKU-INTERNO-9");
    }

    @Test
    @DisplayName("Comprador: un campo nuevo con nombre de costo, margen o comisión obliga a decidir si es público")
    void compradorNoVeCamposNuevosConNombreDeCosto() throws Exception {
        JsonNode json = serializar(false);
        Set<String> sospechosos = new TreeSet<>();
        recogerSospechosos(json, sospechosos);
        assertThat(sospechosos).isSubsetOf(PUBLICOS_CON_NOMBRE_DE_COSTO);
    }

    private static void recogerSospechosos(JsonNode nodo, Set<String> acumulado) {
        if (nodo.isObject()) {
            nodo.fields().forEachRemaining(e -> {
                if (SUENA_A_INTERNO.matcher(e.getKey()).find()) acumulado.add(e.getKey());
                recogerSospechosos(e.getValue(), acumulado);
            });
        } else if (nodo.isArray()) {
            nodo.forEach(n -> recogerSospechosos(n, acumulado));
        }
    }

    @Test
    void duenoLosVe() throws Exception {
        JsonNode json = serializar(true);
        assertThat(json.get("utilidadBruta").asInt()).isEqualTo(6_000);
        assertThat(json.get("margenGananciaPedido").decimalValue()).isEqualByComparingTo(MARGEN);
        assertThat(json.get("resolucionNota").asText()).isEqualTo(NOTA_INTERNA);
        assertThat(json.get("items").get(0).get("costoUnitarioMomento").asInt()).isEqualTo(4_000);
        assertThat(json.get("items").get(0).get("producto").get("precioCompra").asInt()).isEqualTo(4_000);
    }
}
