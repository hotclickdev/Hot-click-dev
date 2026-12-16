package com.hotclick.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Rutas de reparto por enlace: admin y repartidor por token")
class RutaEntregaTest extends BaseIntegrationTest {

    private static final ObjectMapper OM = new ObjectMapper();

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private PagoRepository pagoRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private RutaEntregaRepository rutaRepository;
    @Autowired private RutaEntregaPedidoRepository paradaRepository;
    @Autowired private CobroQrParadaRepository cobroQrRepository;

    private Empresa empresa;
    private Bodega bodega;
    private Pedido pagado1;
    private Pedido pagado2;
    private Pedido contraEntrega;
    private Pedido retiro;

    @BeforeEach
    void setUp() {
        Empresa e = new Empresa();
        e.setNombreEmpresa("Tienda Ruta Prueba");
        e.setSlug("tienda-ruta-prueba");
        e.setCorreoEmpresa("ruta-prueba@test.cr");
        e.setTelefonoEmpresa("00000020");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(e);

        Bodega b = new Bodega();
        b.setNombreBodega("Bodega Ruta");
        b.setDireccionExacta("Calle Ficticia 1");
        b.setTelefono("00000030");
        b.setHorarioApertura(java.time.LocalTime.of(8, 0));
        b.setHorarioCierre(java.time.LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegaRepository.saveAndFlush(b);

        pagado1 = crearPedido("ORD-RUTA-001", "SINPE", "ENVIO_NORMAL_GAM", Constants.PEDIDO_PAGADO);
        pagoCapturado(pagado1);
        pagado2 = crearPedido("ORD-RUTA-002", "SINPE", "ENVIO_NORMAL_GAM", Constants.PEDIDO_PAGADO);
        pagoCapturado(pagado2);
        contraEntrega = crearPedido("ORD-RUTA-003", "CONTRA_ENTREGA", "ENVIO_NORMAL_GAM", Constants.PEDIDO_PENDIENTE);
        retiro = crearPedido("ORD-RUTA-004", "SINPE", Constants.ENVIO_RETIRO, Constants.PEDIDO_PAGADO);
    }

    @AfterEach
    void tearDown() {
        cobroQrRepository.deleteAll();
        paradaRepository.deleteAll();
        rutaRepository.deleteAll();
        pagoRepository.deleteAll();
        pedidoRepository.deleteAll();
        bodegaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    // ── Admin ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("crear devuelve url y WhatsApp; en la base solo queda el SHA-256 del token")
    void crearGuardaSoloHash() throws Exception {
        MvcResult r = crear(pagado1.getId(), contraEntrega.getId());
        JsonNode data = OM.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("data");
        String url = data.get("url").asText();
        String token = url.substring(url.lastIndexOf('/') + 1);
        assertThat(url).endsWith("/repartidor/" + token);
        assertThat(token).hasSize(43); // 32 bytes en base64url sin relleno
        assertThat(data.get("whatsappUrl").asText()).startsWith("https://wa.me/50600000040?text=")
            .contains(java.net.URLEncoder.encode(url, StandardCharsets.UTF_8));

        RutaEntrega ruta = rutaRepository.findById(data.get("id").asLong()).orElseThrow();
        assertThat(ruta.getTokenHash()).isEqualTo(sha256(token)).isNotEqualTo(token);
        assertThat(ruta.getExpiraEn()).isAfter(LocalDateTime.now(Constants.ZONA_CR).plusHours(24));
    }

    @Test
    @DisplayName("solo pedidos de Envío Normal, despachables y fuera de otra ruta activa")
    void validaciones() throws Exception {
        crearConCuerpo(adminToken, body(retiro.getId())).andExpect(status().isBadRequest());
        Pedido cancelado = crearPedido("ORD-RUTA-005", "CONTRA_ENTREGA", "ENVIO_NORMAL_GAM", Constants.PEDIDO_CANCELADO);
        crearConCuerpo(adminToken, body(cancelado.getId())).andExpect(status().isBadRequest());
        Pedido sinPago = crearPedido("ORD-RUTA-006", "SINPE", "ENVIO_NORMAL_GAM", Constants.PEDIDO_PENDIENTE);
        crearConCuerpo(adminToken, body(sinPago.getId())).andExpect(status().isBadRequest());

        crear(pagado1.getId());
        crearConCuerpo(adminToken, body(pagado1.getId())).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("El pedido " + pagado1.getId() + " ya está en otra ruta activa."));
    }

    @Test
    @DisplayName("la API de admin es solo del ADMIN de plataforma")
    void soloAdmin() throws Exception {
        crearConCuerpo(userToken, body(pagado1.getId())).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/rutas").header("Authorization", userToken)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/rutas")).andExpect(status().isUnauthorized());
        assertThat(rutaRepository.count()).isZero();
    }

    // ── Público por token ────────────────────────────────────────────────────

    @Test
    @DisplayName("GET por token: solo los datos de reparto, nada de precios, correos ni la cuenta")
    void datosMinimos() throws Exception {
        String token = token(crear(pagado1.getId(), contraEntrega.getId()));
        JsonNode data = OM.readTree(mockMvc.perform(get("/api/repartidor/" + token))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
            .get("data");

        assertThat(campos(data)).containsExactlyInAnyOrder("repartidor", "fecha", "paradas");
        JsonNode p1 = data.get("paradas").get(0);
        assertThat(campos(p1)).containsExactlyInAnyOrder("pedidoId", "numeroPedido", "orden", "resultado",
            "comprador", "direccion", "negocio", "cobrarEfectivo", "cobroQr");
        // M-QR: sin cobro por QR el campo va vacío (nunca ids internos ni la sesión de ONVO).
        assertThat(p1.get("cobroQr").isNull()).isTrue();
        assertThat(campos(p1.get("comprador"))).containsExactlyInAnyOrder("nombre", "telefono");
        assertThat(campos(p1.get("direccion"))).containsExactlyInAnyOrder("texto");
        assertThat(campos(p1.get("negocio"))).containsExactlyInAnyOrder("nombre", "telefono", "direccionRecogida");

        assertThat(p1.get("numeroPedido").asText()).isEqualTo("ORD-RUTA-001");
        assertThat(p1.get("orden").asInt()).isEqualTo(1);
        assertThat(p1.get("cobrarEfectivo").asLong()).isZero(); // ya pagado
        assertThat(p1.get("negocio").get("direccionRecogida").asText()).isEqualTo("Calle Ficticia 1");
        JsonNode p2 = data.get("paradas").get(1);
        assertThat(p2.get("orden").asInt()).isEqualTo(2);
        assertThat(p2.get("cobrarEfectivo").asLong()).isEqualTo(15000); // contra entrega: pedido completo
        assertThat(data.toString()).doesNotContain("@", "totalPedido", "subtotal", "utilidad", "ORD-RUTA-002");
    }

    @Test
    @DisplayName("aislamiento: un token no ve ni toca pedidos de otra ruta")
    void aislamiento() throws Exception {
        String tokenA = token(crear(pagado1.getId()));
        token(crear(pagado2.getId()));

        String ajeno = mockMvc.perform(post("/api/repartidor/" + tokenA + "/pedidos/" + pagado2.getId() + "/entregado")
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        mockMvc.perform(post("/api/repartidor/" + tokenA + "/pedidos/" + pagado2.getId() + "/no-entregado")
                .contentType(MediaType.APPLICATION_JSON).content("{\"motivo\":\"x\"}"))
            .andExpect(status().isNotFound());
        assertThat(pedidoRepository.findById(pagado2.getId()).orElseThrow().getEstadoPedido())
            .isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(sinHora(ajeno)).isEqualTo(cuerpo404("token-que-no-existe-aaaaaaaaaaaaaaaaaaaaaaaaaaaa"));
    }

    @Test
    @DisplayName("entregado: pedido ENTREGADO por la máquina de estados, efectivo guardado e idempotente")
    void entregadoIdempotente() throws Exception {
        String token = token(crear(pagado1.getId()));
        String url = "/api/repartidor/" + token + "/pedidos/" + pagado1.getId() + "/entregado";

        mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"efectivoRecibido\":5000}"))
            .andExpect(status().isOk());
        mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"efectivoRecibido\":9999}"))
            .andExpect(status().isOk());

        assertThat(pedidoRepository.findById(pagado1.getId()).orElseThrow().getEstadoPedido())
            .isEqualTo(Constants.PEDIDO_ENTREGADO);
        RutaEntregaPedido parada = paradaRepository.findAll().get(0);
        assertThat(parada.getResultado()).isEqualTo(RutaEntregaPedido.ENTREGADO);
        assertThat(parada.getEfectivoReportado()).isEqualTo(5000);

        // Ya entregada: no se puede pasar a no entregada.
        mockMvc.perform(post("/api/repartidor/" + token + "/pedidos/" + pagado1.getId() + "/no-entregado")
                .contentType(MediaType.APPLICATION_JSON).content("{\"motivo\":\"no estaba\"}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("S-041: contra entrega sin pagar: el repartidor entrega (200), nada se acredita hasta que el ADMIN confirma el efectivo")
    void contraEntregaSinPagarSeEntrega() throws Exception {
        Pedido ce = crearPedido("ORD-RUTA-CE1", "CONTRA_ENTREGA", "ENVIO_NORMAL_GAM", Constants.PEDIDO_PENDIENTE);
        String token = token(crear(ce.getId()));
        mockMvc.perform(post("/api/repartidor/" + token + "/pedidos/" + ce.getId() + "/entregado")
                .contentType(MediaType.APPLICATION_JSON).content("{\"efectivoRecibido\":15000}"))
            .andExpect(status().isOk());
        assertThat(pedidoRepository.findById(ce.getId()).orElseThrow().getEstadoPedido())
            .isEqualTo(Constants.PEDIDO_ENTREGADO);
        // El negocio no confirma el efectivo; el admin sí.
        mockMvc.perform(put("/api/pedidos/" + ce.getId() + "/efectivo-recibido").header("Authorization", userToken))
            .andExpect(status().isForbidden());
        // Antes de confirmar la lista de admin trae el monto a cobrar y efectivoConfirmado=false (S-043).
        mockMvc.perform(get("/api/admin/rutas").header("Authorization", adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].paradas[0].cobrarEfectivo").value(15000))
            .andExpect(jsonPath("$.data[0].paradas[0].efectivoConfirmado").value(false));
        mockMvc.perform(put("/api/pedidos/" + ce.getId() + "/efectivo-recibido").header("Authorization", adminToken))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/rutas").header("Authorization", adminToken))
            .andExpect(jsonPath("$.data[0].paradas[0].efectivoConfirmado").value(true));
    }

    @Test
    @DisplayName("no entregado: guarda el motivo (máx. 200) y el pedido no cambia de estado")
    void noEntregado() throws Exception {
        String token = token(crear(pagado1.getId()));
        String url = "/api/repartidor/" + token + "/pedidos/" + pagado1.getId() + "/no-entregado";

        mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"motivo\":\"\"}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON)
                .content("{\"motivo\":\"" + "x".repeat(201) + "\"}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"motivo\":\"Nadie en casa\"}"))
            .andExpect(status().isOk());

        RutaEntregaPedido parada = paradaRepository.findAll().get(0);
        assertThat(parada.getResultado()).isEqualTo(RutaEntregaPedido.NO_ENTREGADO);
        assertThat(parada.getMotivo()).isEqualTo("Nadie en casa");
        assertThat(pedidoRepository.findById(pagado1.getId()).orElseThrow().getEstadoPedido())
            .isEqualTo(Constants.PEDIDO_PAGADO);

        mockMvc.perform(get("/api/admin/rutas").header("Authorization", adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].estado").value("ACTIVA"))
            .andExpect(jsonPath("$.data[0].paradas[0].resultado").value("NO_ENTREGADO"))
            .andExpect(jsonPath("$.data[0].paradas[0].motivo").value("Nadie en casa"));
    }

    @Test
    @DisplayName("revocada o vencida: el mismo 404 que un token inexistente")
    void revocadaYVencida() throws Exception {
        String esperado = cuerpo404("token-que-no-existe-aaaaaaaaaaaaaaaaaaaaaaaaaaaa");

        MvcResult r1 = crear(pagado1.getId());
        String revocada = token(r1);
        long id = OM.readTree(r1.getResponse().getContentAsString()).get("data").get("id").asLong();
        mockMvc.perform(post("/api/admin/rutas/" + id + "/revocar").header("Authorization", adminToken))
            .andExpect(status().isOk());
        assertThat(cuerpo404(revocada)).isEqualTo(esperado);
        mockMvc.perform(post("/api/repartidor/" + revocada + "/pedidos/" + pagado1.getId() + "/entregado"))
            .andExpect(status().isNotFound());

        String vencida = token(crear(pagado2.getId()));
        jdbcTemplate.update("UPDATE hot_click_ruta_entrega SET expira_en = ? WHERE token_hash = ?",
            LocalDateTime.now(Constants.ZONA_CR).minusMinutes(1), sha256(vencida));
        assertThat(cuerpo404(vencida)).isEqualTo(esperado);

        // Al revocar o vencer, el pedido puede ir en una ruta nueva.
        crear(pagado1.getId(), pagado2.getId());
        mockMvc.perform(post("/api/admin/rutas/999999/revocar").header("Authorization", adminToken))
            .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("M-QR: cobro por QR es público por token (sin 401), 404 con token ajeno o revocado, 409 si ya está pagado")
    void cobroQrPorToken() throws Exception {
        MvcResult r = crear(pagado1.getId());
        String token = token(r);
        String tokenB = token(crear(pagado2.getId()));

        // Ya pagado (tarjeta): no hay efectivo que cobrar por QR.
        mockMvc.perform(post("/api/repartidor/" + token + "/pedidos/" + pagado1.getId() + "/cobro-qr"))
            .andExpect(status().isConflict());
        // Token de otra ruta y token inexistente: el mismo 404.
        mockMvc.perform(post("/api/repartidor/" + tokenB + "/pedidos/" + pagado1.getId() + "/cobro-qr"))
            .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/repartidor/token-que-no-existe/pedidos/" + pagado1.getId() + "/cobro-qr/cancelar"))
            .andExpect(status().isNotFound());
        // Sin QR abierto no hay nada que cancelar.
        mockMvc.perform(post("/api/repartidor/" + token + "/pedidos/" + pagado1.getId() + "/cobro-qr/cancelar"))
            .andExpect(status().isConflict());
        // Ruta revocada: 404.
        long id = OM.readTree(r.getResponse().getContentAsString()).get("data").get("id").asLong();
        mockMvc.perform(post("/api/admin/rutas/" + id + "/revocar").header("Authorization", adminToken))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/repartidor/" + token + "/pedidos/" + pagado1.getId() + "/cobro-qr"))
            .andExpect(status().isNotFound());
        assertThat(cobroQrRepository.count()).isZero();
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private MvcResult crear(Long... ids) throws Exception {
        return crearConCuerpo(adminToken, body(ids)).andExpect(status().isOk()).andReturn();
    }

    private org.springframework.test.web.servlet.ResultActions crearConCuerpo(String auth, String json) throws Exception {
        return mockMvc.perform(post("/api/admin/rutas").header("Authorization", auth)
            .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String body(Long... ids) {
        StringBuilder sb = new StringBuilder();
        for (Long id : ids) sb.append(sb.length() == 0 ? "" : ",").append(id);
        return "{\"nombreRepartidor\":\"Repartidor Prueba\",\"telefonoWhatsapp\":\"0000-0040\",\"pedidoIds\":["
            + sb + "]}";
    }

    private static String token(MvcResult r) throws Exception {
        String url = OM.readTree(r.getResponse().getContentAsString()).get("data").get("url").asText();
        return url.substring(url.lastIndexOf('/') + 1);
    }

    /** Cuerpo del 404 sin la hora de la respuesta (lo único que cambia entre dos llamadas). */
    private String cuerpo404(String token) throws Exception {
        return sinHora(mockMvc.perform(get("/api/repartidor/" + token)).andExpect(status().isNotFound())
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static String sinHora(String json) {
        return json.replaceAll("\"timestamp\":\"[^\"]*\"", "");
    }

    private static Set<String> campos(JsonNode nodo) {
        Set<String> s = new TreeSet<>();
        nodo.fieldNames().forEachRemaining(s::add);
        return s;
    }

    private static String sha256(String token) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(token.getBytes(StandardCharsets.UTF_8)));
    }

    private Pedido crearPedido(String numero, String metodoPago, String metodoEnvio, String estado) {
        Pedido p = new Pedido();
        p.setNumeroPedido(numero);
        p.setFechaPedido(LocalDateTime.now());
        p.setEstadoPedido(estado);
        p.setUsuarioFinal(testUser);
        p.setBodega(bodega);
        p.setEmpresa(empresa);
        p.setSubtotal(15000);
        p.setTotalPedido(15000);
        p.setCostoTotalProductos(10000);
        p.setUtilidadBruta(5000);
        p.setMetodoPago(metodoPago);
        p.setMetodoEnvio(metodoEnvio);
        p.setDireccionEntrega("Señas ficticias, cantón de prueba");
        p.setCostoEnvio(0);
        p.setDescuentoTotal(0);
        p.setMontoImpuesto(0);
        p.setAplicaImpuesto(false);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setItems(new ArrayList<>());
        return pedidoRepository.saveAndFlush(p);
    }

    private void pagoCapturado(Pedido pedido) {
        Pago pago = new Pago();
        pago.setMerchantToken("tok-" + java.util.UUID.randomUUID());
        pago.setMonto(pedido.getTotalPedido());
        pago.setProveedor(Constants.PROVEEDOR_SINPE);
        pago.setEstadoPago(Constants.PAGO_CAPTURADO);
        pago.setPedido(pedido);
        pago.setUsuario(pedido.getUsuarioFinal());
        pago.setFechaCreacion(LocalDateTime.now());
        pagoRepository.saveAndFlush(pago);
    }
}
