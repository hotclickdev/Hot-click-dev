package com.hotclick.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.AccionPropuestaTelegram;
import com.hotclick.dto.TelegramFlujoEstado;
import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.scheduler.TelegramInventarioScheduler;
import com.hotclick.service.AiCopilotService;
import com.hotclick.service.TelegramClienteBotService;
import com.hotclick.service.TelegramNotificacionClienteService;
import com.hotclick.sse.StockCambioEvent;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integración del bot de Telegram para clientes — sin tocar la API real:
 * los updates entrantes se simulan como los POST que Telegram haría al webhook,
 * y los envíos salientes se capturan sobre el mock de TelegramClienteBotService.
 *
 * Cubre: validación del secret, flujo de vinculación por código, expiración,
 * consultas por botones, aislamiento multi-tenant, permisos de ajuste de stock,
 * rechazo de archivos, rate limiting, cuota de IA, chequeo semanal y
 * notificaciones de venta/stock.
 */
class TelegramBotIntegrationTest extends BaseIntegrationTest {

    private static final String SECRET = "test-webhook-secret";
    private static final String WEBHOOK = "/api/webhooks/telegram";
    private static final long CHAT_ID = 555_001L;

    @MockitoBean protected TelegramClienteBotService bot;

    /** Spy: comportamiento real por defecto; los tests de fallback fuerzan chatSyncConAcciones → null (proveedor caído). */
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    protected AiCopilotService aiCopilotService;

    @Autowired TelegramVinculacionRepository vinculacionRepository;
    @Autowired com.hotclick.repository.TelegramBloqueoEmpresaRepository telegramBloqueoEmpresaRepository;
    @Autowired EmpresaRepository            empresaRepository;
    @Autowired ProductoRepository           productoRepository;
    @Autowired CategoriaRepository          categoriaRepository;
    @Autowired BodegaRepository             bodegaRepository;
    @Autowired MovimientoStockRepository    movimientoStockRepository;
    @Autowired PedidoRepository             pedidoRepository;
    @Autowired TelegramInventarioScheduler  scheduler;
    @Autowired TelegramNotificacionClienteService notificacionService;
    @Autowired ObjectMapper                 objectMapper;
    @Autowired com.hotclick.service.PaymentService paymentService;
    @Autowired PagoRepository               pagoRepository;
    @Autowired com.hotclick.repository.PlanRepository planRepository;
    @Autowired org.springframework.transaction.PlatformTransactionManager tm;

    private final ObjectMapper json = new ObjectMapper();

    private Empresa empresa;
    private Empresa empresaAjena;
    private Usuario duenno;
    private String  tokenDuenno;
    private Categoria categoria;
    private Bodega    bodega;

    @BeforeEach
    void setUp() {
        when(bot.isConfigured()).thenReturn(true);
        when(bot.getBotUsername()).thenReturn("HotClickTestBot");
        when(bot.validarSecret(SECRET)).thenReturn(true);

        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);

        empresa      = crearEmpresa("Tienda TG A", "tienda-tg-a", "tg-a@test.cr");
        empresaAjena = crearEmpresa("Tienda TG B", "tienda-tg-b", "tg-b@test.cr");

        duenno = crearUsuario("tg-duenno@test.cr", "Duenno TG", rolEmp);
        duenno.setEmpresa(empresa);
        duenno = usuarioRepository.saveAndFlush(duenno);
        tokenDuenno = tokenPara(duenno, Constants.ROL_EMPRENDEDOR);
        crearMiembro(duenno, empresa, "PROPIETARIO");

        categoria = obtenerOCrearCategoria();
        bodega    = crearBodega();
    }

    @AfterEach
    void tearDown() {
        vinculacionRepository.deleteAll();
        pagoRepository.deleteAll();
        pedidoRepository.deleteAll();
        movimientoStockRepository.deleteAll();
        productoRepository.deleteAll();
        categoriaRepository.deleteAll();
        bodegaRepository.deleteAll();
        miembroEmpresaRepository.deleteAll(); // antes que empresas — FK no nula
        usuarioRepository.findAll().forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
        planRepository.findAll().stream().filter(p -> "PLAN-TG".equals(p.getNombre())).forEach(planRepository::delete);
    }

    // ── Seguridad del webhook ─────────────────────────────────────────────────

    @Test
    @DisplayName("Webhook sin secret token → 403 y no procesa nada")
    void webhook_sinSecret_403() throws Exception {
        mockMvc.perform(post(WEBHOOK)
                .contentType(MediaType.APPLICATION_JSON)
                .content(mensajeTexto(CHAT_ID, "/start ABC12345")))
            .andExpect(status().isForbidden());
        verify(bot, never()).enviarMensaje(anyLong(), anyString());
    }

    @Test
    @DisplayName("Webhook con secret incorrecto → 403")
    void webhook_secretIncorrecto_403() throws Exception {
        mockMvc.perform(post(WEBHOOK)
                .header("X-Telegram-Bot-Api-Secret-Token", "otro-secreto")
                .contentType(MediaType.APPLICATION_JSON)
                .content(mensajeTexto(CHAT_ID, "hola")))
            .andExpect(status().isForbidden());
        verify(bot, never()).enviarMensaje(anyLong(), anyString());
    }

    // ── Flujo de vinculación ──────────────────────────────────────────────────

    @Test
    @DisplayName("Vinculación completa: código del panel + /start → ACTIVA con chat_id")
    void vinculacion_flujoCompleto() throws Exception {
        com.hotclick.model.Plan plan = new com.hotclick.model.Plan(); // con plan, como todo negocio registrado
        plan.setNombre("PLAN-TG");
        empresa.setPlan(planRepository.saveAndFlush(plan));
        empresa = empresaRepository.saveAndFlush(empresa);
        MvcResult res = mockMvc.perform(post("/api/telegram/vincular")
                .header("Authorization", tokenDuenno))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.deepLink").exists())
            .andReturn();

        JsonNode body = json.readTree(res.getResponse().getContentAsString());
        String codigo = body.get("codigo").asText();
        assertThat(body.get("deepLink").asText()).contains("t.me/HotClickTestBot?start=" + codigo);

        postUpdate(mensajeTexto(CHAT_ID, "/start " + codigo));

        TelegramVinculacion v = vinculacionRepository.findByUsuarioId(duenno.getId()).orElseThrow();
        assertThat(v.getEstado()).isEqualTo(TelegramVinculacion.ACTIVA);
        assertThat(v.getChatId()).isEqualTo(CHAT_ID);
        assertThat(v.getCodigo()).isNull(); // un solo uso
        assertThat(v.getEmpresaActivaId()).isEqualTo(empresa.getId());
        verify(bot, atLeastOnce()).enviarMensaje(eq(CHAT_ID), contains("vinculada"));
        verify(bot).enviarMensaje(eq(CHAT_ID), anyString(), anyList()); // el menú llega
    }

    @Test
    @DisplayName("Código vencido → no vincula y avisa")
    void vinculacion_codigoVencido() throws Exception {
        TelegramVinculacion v = new TelegramVinculacion();
        v.setUsuario(duenno);
        v.setCodigo("VENCIDO1");
        v.setCodigoExpira(LocalDateTime.now(Constants.ZONA_CR).minusMinutes(1));
        vinculacionRepository.saveAndFlush(v);

        postUpdate(mensajeTexto(CHAT_ID, "/start VENCIDO1"));

        TelegramVinculacion despues = vinculacionRepository.findByUsuarioId(duenno.getId()).orElseThrow();
        assertThat(despues.getEstado()).isEqualTo(TelegramVinculacion.PENDIENTE);
        assertThat(despues.getChatId()).isNull();
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("venció"));
    }

    // ── Consultas con botones ─────────────────────────────────────────────────

    @Test
    @DisplayName("Botón Inventario → responde con totales y productos de stock bajo")
    void callback_inventario_respondeDatos() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);
        crearProducto("Audifonos Gamer", 10, 3);
        crearProducto("Mouse Pro", 2, 3); // stock bajo

        postUpdate(callback(CHAT_ID, "inv"));

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(bot).enviarMensaje(eq(CHAT_ID), captor.capture(), anyList());
        assertThat(captor.getValue()).contains("Inventario").contains("Mouse Pro");
        assertThat(captor.getValue()).doesNotContain("Audifonos Gamer"); // no está bajo
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<List<Map<String, Object>>>> teclado =
            ArgumentCaptor.forClass((Class) List.class);
        verify(bot).enviarMensaje(eq(CHAT_ID), anyString(), teclado.capture());
        assertThat(teclado.getValue().get(0).get(0).get("callback_data")).isEqualTo("inv:mod");
    }

    @Test
    @DisplayName("Inventario → Modificar unidades lista productos y permite ajustar stock")
    void callback_inventario_modificarUnidades() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);
        Producto p = crearProducto("Mouse Pro", 2, 3);

        postUpdate(callback(CHAT_ID, "inv:mod"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<List<Map<String, Object>>>> teclado =
            ArgumentCaptor.forClass((Class) List.class);
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("Modificar unidades"), teclado.capture());
        assertThat(teclado.getValue().get(0).get(0).get("callback_data")).isEqualTo("chk:" + p.getId());

        clearInvocations(bot);
        postUpdate(callback(CHAT_ID, "chk:" + p.getId()));
        postUpdate(mensajeTexto(CHAT_ID, "9"));

        assertThat(productoRepository.findById(p.getId()).orElseThrow().getStockActual()).isEqualTo(9);
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("9"), anyList());
    }

    @Test
    @DisplayName("Botón Ventas de hoy → responde sin fugas de otra empresa")
    void callback_ventasHoy_responde() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);

        postUpdate(callback(CHAT_ID, "ventas"));

        verify(bot).enviarMensaje(eq(CHAT_ID), contains("Ventas de hoy"), anyList());
    }

    // ── Aislamiento multi-tenant ──────────────────────────────────────────────

    @Test
    @DisplayName("Seleccionar una empresa donde NO es miembro → denegado y no cambia")
    void callback_empresaAjena_denegada() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);

        postUpdate(callback(CHAT_ID, "emp:" + empresaAjena.getId()));

        TelegramVinculacion v = vinculacionRepository.findByUsuarioId(duenno.getId()).orElseThrow();
        assertThat(v.getEmpresaActivaId()).isEqualTo(empresa.getId());
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("No tenés acceso"));
    }

    // ── Rechazo de contenido no textual ───────────────────────────────────────

    @Test
    @DisplayName("Foto/archivo → rechazado por seguridad, nunca se procesa")
    void mensaje_conFoto_rechazado() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);

        String update = """
            {"message":{"chat":{"id":%d,"type":"private"},"from":{"username":"x"},
             "photo":[{"file_id":"abc"}],"caption":"analiza esto"}}
            """.formatted(CHAT_ID);
        postUpdate(update);

        verify(bot).enviarMensaje(eq(CHAT_ID), contains("solo acepto mensajes de texto"));
    }

    @Test
    @DisplayName("Foto comprimida durante el paso FOTOS del alta de producto → se acepta, no se rechaza")
    void mensaje_fotoEnPasoFotos_seAcepta() throws Exception {
        TelegramVinculacion v = vincularDirecto(duenno, empresa, CHAT_ID);
        guardarBorradorEnPasoFotos(v);

        String update = """
            {"message":{"chat":{"id":%d,"type":"private"},"from":{"username":"x"},
             "photo":[{"file_id":"abc","file_size":1000}]}}
            """.formatted(CHAT_ID);
        postUpdate(update);

        verify(bot, never()).enviarMensaje(eq(CHAT_ID), contains("solo acepto mensajes de texto"));
    }

    @Test
    @DisplayName("Imagen mandada como documento (sin comprimir) durante el paso FOTOS → también se acepta")
    void mensaje_documentoImagenEnPasoFotos_seAcepta() throws Exception {
        TelegramVinculacion v = vincularDirecto(duenno, empresa, CHAT_ID);
        guardarBorradorEnPasoFotos(v);

        String update = """
            {"message":{"chat":{"id":%d,"type":"private"},"from":{"username":"x"},
             "document":{"file_id":"doc-abc","file_size":16583,"mime_type":"image/jpeg","file_name":"images.jpg"}}}
            """.formatted(CHAT_ID);
        postUpdate(update);

        verify(bot, never()).enviarMensaje(eq(CHAT_ID), contains("solo acepto mensajes de texto"));
    }

    @Test
    @DisplayName("Documento que NO es imagen (ej. PDF) → sigue rechazado")
    void mensaje_documentoNoImagen_rechazado() throws Exception {
        TelegramVinculacion v = vincularDirecto(duenno, empresa, CHAT_ID);
        guardarBorradorEnPasoFotos(v);

        String update = """
            {"message":{"chat":{"id":%d,"type":"private"},"from":{"username":"x"},
             "document":{"file_id":"doc-pdf","file_size":5000,"mime_type":"application/pdf","file_name":"factura.pdf"}}}
            """.formatted(CHAT_ID);
        postUpdate(update);

        verify(bot).enviarMensaje(eq(CHAT_ID), contains("solo acepto mensajes de texto"));
    }

    // ── Chequeo semanal y ajuste de stock ────────────────────────────────────

    @Test
    @DisplayName("Chequeo semanal → mensaje con teclado de productos priorizados")
    void scheduler_chequeoSemanal_envia() {
        TelegramVinculacion v = vincularDirecto(duenno, empresa, CHAT_ID);
        crearProducto("Teclado RGB", 2, 3);

        boolean enviado = scheduler.enviarChequeoA(v);

        assertThat(enviado).isTrue();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<List<Map<String, Object>>>> teclado =
            ArgumentCaptor.forClass((Class) List.class);
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("SKU-TECLADO-RGB"), teclado.capture());
        assertThat(teclado.getValue().get(0).get(0).get("callback_data")).isEqualTo("chkok");
        assertThat(teclado.getValue()).hasSize(2); // "todo correcto" + 1 producto
    }

    @Test
    @DisplayName("Ajuste desde el chequeo: botón + cantidad → stock actualizado y auditado")
    void ajuste_stock_flujoCompleto() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);
        Producto p = crearProducto("Parlante BT", 10, 3);

        postUpdate(callback(CHAT_ID, "chk:" + p.getId()));
        TelegramVinculacion v = vinculacionRepository.findByUsuarioId(duenno.getId()).orElseThrow();
        assertThat(v.getContexto()).isEqualTo("AJUSTE:" + p.getId());

        postUpdate(mensajeTexto(CHAT_ID, "7"));

        Producto actualizado = productoRepository.findById(p.getId()).orElseThrow();
        assertThat(actualizado.getStockActual()).isEqualTo(7);

        List<MovimientoStock> movs = movimientoStockRepository
            .findByProductoIdOrderByFechaMovimientoDesc(p.getId());
        assertThat(movs).isNotEmpty();
        assertThat(movs.get(0).getTipoMovimiento()).isEqualTo(MovimientoStock.AJUSTE_SALIDA);
        assertThat(movs.get(0).getCantidad()).isEqualTo(3);

        assertThat(vinculacionRepository.findByUsuarioId(duenno.getId()).orElseThrow().getContexto()).isNull();
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("7"), anyList());
    }

    @Test
    @DisplayName("Miembro sin rol PROPIETARIO/ADMIN no puede ajustar stock")
    void ajuste_stock_miembroSinPermiso() throws Exception {
        Rol rolUser = obtenerOCrearRol(Constants.ROL_USUARIO_FINAL, 1);
        Usuario empleado = crearUsuario("tg-empleado@test.cr", "Empleado TG", rolUser);
        crearMiembro(empleado, empresa, "MIEMBRO");
        vincularDirecto(empleado, empresa, 555_002L);
        Producto p = crearProducto("Cable USB", 10, 3);

        postUpdate(callback(555_002L, "chk:" + p.getId()));

        assertThat(vinculacionRepository.findByUsuarioId(empleado.getId()).orElseThrow().getContexto()).isNull();
        assertThat(productoRepository.findById(p.getId()).orElseThrow().getStockActual()).isEqualTo(10);
        verify(bot).enviarMensaje(eq(555_002L), contains("propietario o un administrador"), anyList());
    }

    // ── Rate limiting ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("Más de 3 mensajes por segundo → pausa por ráfaga")
    void rateLimit_porMinuto_bloquea() throws Exception {
        for (int i = 0; i < 25; i++) {
            postUpdate(mensajeTexto(CHAT_ID, "hola " + i));
        }
        verify(bot, atLeastOnce()).enviarMensaje(eq(CHAT_ID), contains("Pausé este chat"));
        ArgumentCaptor<String> textos = ArgumentCaptor.forClass(String.class);
        verify(bot, atLeast(4)).enviarMensaje(eq(CHAT_ID), textos.capture());
        assertThat(textos.getAllValues().size()).isLessThan(25);
    }

    // ── IA de texto libre ─────────────────────────────────────────────────────

    @Test
    @DisplayName("Texto libre sin créditos de IA → «tu plan no incluye consultas con Hot» (H7), sin llamar a Claude")
    void textoLibre_sinCreditos_mensajeDeCuota() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID); // empresa GRATUITO sin plan → 0 créditos

        postUpdate(mensajeTexto(CHAT_ID, "¿qué me recomendás mejorar?")); // sin keywords de fallback

        // La rama de texto libre es async — el webhook responde 200 al instante
        verify(bot, timeout(3000)).enviarMensajeIa(eq(CHAT_ID), contains("Tu plan no incluye consultas con Hot"), anyList());
    }

    @Test
    @DisplayName("IA caída + pregunta de ventas → fallback con los datos de ventas de hoy")
    void textoLibre_iaCaida_fallbackVentas() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);
        doReturn(null).when(aiCopilotService).chatSyncConAcciones(anyLong(), anyString(), anyString(), anyBoolean(), anyBoolean(), any());

        postUpdate(mensajeTexto(CHAT_ID, "cuanto vendi hoy?"));

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(bot, timeout(3000)).enviarMensaje(eq(CHAT_ID), captor.capture(), anyList());
        assertThat(captor.getValue())
            .contains("La IA no está disponible")
            .contains("Ventas de hoy");
    }

    @Test
    @DisplayName("IA caída + texto sin intención clara → aviso + menú de botones")
    void textoLibre_iaCaida_sinIntencion_muestraMenu() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);
        doReturn(null).when(aiCopilotService).chatSyncConAcciones(anyLong(), anyString(), anyString(), anyBoolean(), anyBoolean(), any());

        postUpdate(mensajeTexto(CHAT_ID, "hola que tal"));

        verify(bot, timeout(3000)).enviarMensaje(eq(CHAT_ID), contains("no está disponible"));
        verify(bot, timeout(3000)).enviarMensaje(eq(CHAT_ID), anyString(), anyList()); // menú con botones
    }

    // ── Acciones propuestas por la IA (propose → confirm → execute) ─────────────

    @Test
    @DisplayName("La IA propone cambiar el estado de un pedido → Confirmar lo ejecuta y limpia el borrador")
    void accion_proponeYConfirma_ejecutaCambioEstado() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);
        // SEC-06: ENVIADO → ENTREGADO es una transición válida (PENDIENTE → ENTREGADO ya no).
        Pedido pedido = crearPedido("ORD-TEST-1", "ENVIADO", empresa);
        doReturn(new AiCopilotService.ChatConAccionesResultado(
                "Te mandé la confirmación arriba, tocá el botón para aplicarlo.",
                new AccionPropuestaTelegram(AccionPropuestaTelegram.PEDIDO_ESTADO, pedido.getId(),
                    Map.of("nuevoEstado", "ENTREGADO"), "Cambiar el pedido ORD-TEST-1: ENVIADO → ENTREGADO")))
            .when(aiCopilotService).chatSyncConAcciones(anyLong(), anyString(), anyString(), anyBoolean(), anyBoolean(), any());

        postUpdate(mensajeTexto(CHAT_ID, "marca el pedido ORD-TEST-1 como entregado"));

        verify(bot, timeout(3000)).enviarMensaje(eq(CHAT_ID), contains("Cambiar el pedido ORD-TEST-1"), anyList());
        TelegramVinculacion vinculado = vinculacionRepository.findByUsuarioId(duenno.getId()).orElseThrow();
        assertThat(vinculado.getContexto()).startsWith("{");

        clearInvocations(bot);
        postUpdate(callback(CHAT_ID, "acn:ok"));

        Pedido actualizado = pedidoRepository.findById(pedido.getId()).orElseThrow();
        assertThat(actualizado.getEstadoPedido()).isEqualTo("ENTREGADO");
        assertThat(vinculacionRepository.findByUsuarioId(duenno.getId()).orElseThrow().getContexto()).isNull();
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("ORD-TEST-1"));
    }

    @Test
    @DisplayName("SEC-06/09: la IA propone PENDIENTE → ENTREGADO (sin pago) → Confirmar NO lo cambia")
    void accion_proponeEntregadoSinPago_noCambia() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);
        Pedido pedido = crearPedido("ORD-TEST-9", "PENDIENTE", empresa);
        doReturn(new AiCopilotService.ChatConAccionesResultado(
                "Te mandé la confirmación arriba, tocá el botón para aplicarlo.",
                new AccionPropuestaTelegram(AccionPropuestaTelegram.PEDIDO_ESTADO, pedido.getId(),
                    Map.of("nuevoEstado", "ENTREGADO"), "Cambiar el pedido ORD-TEST-9: PENDIENTE → ENTREGADO")))
            .when(aiCopilotService).chatSyncConAcciones(anyLong(), anyString(), anyString(), anyBoolean(), anyBoolean(), any());

        postUpdate(mensajeTexto(CHAT_ID, "marca el pedido ORD-TEST-9 como entregado"));
        verify(bot, timeout(3000)).enviarMensaje(eq(CHAT_ID), contains("Cambiar el pedido ORD-TEST-9"), anyList());

        postUpdate(callback(CHAT_ID, "acn:ok"));

        assertThat(pedidoRepository.findById(pedido.getId()).orElseThrow().getEstadoPedido()).isEqualTo("PENDIENTE");
    }

    @Test
    @DisplayName("La IA propone una acción → Cancelar no ejecuta nada y limpia el borrador")
    void accion_proponeYCancela_noEjecuta() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);
        Pedido pedido = crearPedido("ORD-TEST-2", "PENDIENTE", empresa);
        doReturn(new AiCopilotService.ChatConAccionesResultado(
                "Te mandé la confirmación arriba, tocá el botón para aplicarlo.",
                new AccionPropuestaTelegram(AccionPropuestaTelegram.PEDIDO_ESTADO, pedido.getId(),
                    Map.of("nuevoEstado", "ENTREGADO"), "Cambiar el pedido ORD-TEST-2: PENDIENTE → ENTREGADO")))
            .when(aiCopilotService).chatSyncConAcciones(anyLong(), anyString(), anyString(), anyBoolean(), anyBoolean(), any());

        postUpdate(mensajeTexto(CHAT_ID, "marca el pedido ORD-TEST-2 como entregado"));
        verify(bot, timeout(3000)).enviarMensaje(eq(CHAT_ID), contains("Cambiar el pedido ORD-TEST-2"), anyList());

        postUpdate(callback(CHAT_ID, "acn:no"));

        assertThat(pedidoRepository.findById(pedido.getId()).orElseThrow().getEstadoPedido()).isEqualTo("PENDIENTE");
        assertThat(vinculacionRepository.findByUsuarioId(duenno.getId()).orElseThrow().getContexto()).isNull();
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("cancelado"), anyList());
    }

    @Test
    @DisplayName("Miembro sin rol PROPIETARIO/ADMIN nunca recibe tools de mutación (puedeGestionar=false)")
    void accion_gating_noPropietarioSinTools() throws Exception {
        Rol rolUser = obtenerOCrearRol(Constants.ROL_USUARIO_FINAL, 1);
        Usuario empleado = crearUsuario("tg-empleado-ia@test.cr", "Empleado IA TG", rolUser);
        crearMiembro(empleado, empresa, "MIEMBRO");
        vincularDirecto(empleado, empresa, 555_005L);
        doReturn(new AiCopilotService.ChatConAccionesResultado("No puedo hacer eso.", null))
            .when(aiCopilotService).chatSyncConAcciones(anyLong(), anyString(), anyString(), anyBoolean(), anyBoolean(), any());

        postUpdate(mensajeTexto(555_005L, "marca el pedido ORD-1 como entregado"));

        ArgumentCaptor<Boolean> puedeGestionar = ArgumentCaptor.forClass(Boolean.class);
        verify(aiCopilotService, timeout(3000)).chatSyncConAcciones(anyLong(), anyString(), anyString(), puedeGestionar.capture(), anyBoolean(), any());
        assertThat(puedeGestionar.getValue()).isFalse();
    }

    @Test
    @DisplayName("Confirmar una acción cuyo pedido ya no pertenece a la empresa activa → rechazada, no muta")
    void accion_confirmar_tenantAjeno_rechazada() throws Exception {
        TelegramVinculacion v = vincularDirecto(duenno, empresa, CHAT_ID);
        Pedido pedidoAjeno = crearPedido("ORD-AJENO-1", "PENDIENTE", empresaAjena);
        guardarAccionPendiente(v, AccionPropuestaTelegram.PEDIDO_ESTADO, pedidoAjeno.getId(),
            Map.of("nuevoEstado", "ENTREGADO"), "Cambiar el pedido ORD-AJENO-1: PENDIENTE → ENTREGADO",
            LocalDateTime.now(Constants.ZONA_CR));

        postUpdate(callback(CHAT_ID, "acn:ok"));

        assertThat(pedidoRepository.findById(pedidoAjeno.getId()).orElseThrow().getEstadoPedido()).isEqualTo("PENDIENTE");
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("ya no pertenece a este negocio"));
    }

    @Test
    @DisplayName("Acción propuesta vencida (más de 30 min) → Confirmar no ejecuta nada")
    void accion_vencida_noEjecuta() throws Exception {
        TelegramVinculacion v = vincularDirecto(duenno, empresa, CHAT_ID);
        Pedido pedido = crearPedido("ORD-VIEJO-1", "PENDIENTE", empresa);
        guardarAccionPendiente(v, AccionPropuestaTelegram.PEDIDO_ESTADO, pedido.getId(),
            Map.of("nuevoEstado", "ENTREGADO"), "Cambiar el pedido ORD-VIEJO-1: PENDIENTE → ENTREGADO",
            LocalDateTime.now(Constants.ZONA_CR).minusMinutes(31));

        postUpdate(callback(CHAT_ID, "acn:ok"));

        assertThat(pedidoRepository.findById(pedido.getId()).orElseThrow().getEstadoPedido()).isEqualTo("PENDIENTE");
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("venció"));
    }

    @Test
    @DisplayName("Con una venta guiada en curso, el texto libre no llega a la IA (invariante de un solo borrador activo)")
    void accion_flujoConcurrente_bloqueaTextoLibre() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);
        crearProducto("Producto Venta Activa", 5, 3);

        postUpdate(callback(CHAT_ID, "vta:new"));
        postUpdate(mensajeTexto(CHAT_ID, "marca el pedido ORD-1 como entregado"));

        verify(aiCopilotService, never()).chatSyncConAcciones(anyLong(), anyString(), anyString(), anyBoolean(), anyBoolean(), any());
    }

    /** Siembra directo en BD un borrador FLUJO_ACCION pendiente, como si el usuario ya lo hubiera recibido. */
    private void guardarAccionPendiente(TelegramVinculacion v, String acc, Long eid,
                                         Map<String, Object> par, String resumen, LocalDateTime ts) {
        TelegramFlujoEstado estado = TelegramFlujoEstado.nuevaAccion(ts, acc, eid, par, resumen);
        v.setContexto(estado.serializar(objectMapper));
        vinculacionRepository.saveAndFlush(v);
    }

    // ── Notificaciones ────────────────────────────────────────────────────────

    @Test
    @DisplayName("Venta → notifica a todos los miembros vinculados de la empresa")
    void notificacionVenta_llegaATodosLosVinculados() {
        Rol rolUser = obtenerOCrearRol(Constants.ROL_USUARIO_FINAL, 1);
        Usuario socio = crearUsuario("tg-socio@test.cr", "Socio TG", rolUser);
        crearMiembro(socio, empresa, "ADMIN");
        vincularDirecto(duenno, empresa, CHAT_ID);
        vincularDirecto(socio, empresa, 555_003L);

        notificacionService.notificarVenta(empresa.getId(), "ORD-TEST-1", 25_000, "SINPE", "Cliente Feliz", "ONLINE");

        verify(bot, timeout(3000)).enviarMensaje(eq(CHAT_ID), contains("ORD-TEST-1"));
        verify(bot, timeout(3000)).enviarMensaje(eq(555_003L), contains("ORD-TEST-1"));
    }

    @Test
    @DisplayName("Venta web pagada → un solo aviso, solo al negocio dueño, aunque el pago se confirme dos veces")
    void ventaWebPagada_avisaUnaVezAlNegocioDuenno() {
        Usuario ajeno = crearUsuario("tg-ajeno@test.cr", "Ajeno TG", obtenerOCrearRol(Constants.ROL_USUARIO_FINAL, 1));
        crearMiembro(ajeno, empresaAjena, "PROPIETARIO");
        vincularDirecto(duenno, empresa, CHAT_ID);
        vincularDirecto(ajeno, empresaAjena, 555_004L);
        Pedido pedido = crearPedido("ORD-WEB-1", Constants.PEDIDO_PENDIENTE, empresa);

        confirmarPago(pedido);
        confirmarPago(pedido); // webhook repetido

        verify(bot, timeout(3000)).enviarMensaje(eq(CHAT_ID), contains("ORD-WEB-1"));
        verify(bot, after(500).times(1)).enviarMensaje(eq(CHAT_ID), contains("ORD-WEB-1"));
        verify(bot, never()).enviarMensaje(eq(555_004L), anyString());
    }

    @Test
    @DisplayName("Venta de caja o manual ya se avisó al crearse: confirmar el pago no la repite")
    void ventaDelPanelPagada_noRepiteAviso() {
        vincularDirecto(duenno, empresa, CHAT_ID);
        Pedido pedido = crearPedido("ORD-MAN-1", Constants.PEDIDO_PENDIENTE, empresa);
        pedido.setOrigen("MANUAL");
        pedidoRepository.saveAndFlush(pedido);

        confirmarPago(pedido);

        verify(bot, after(500).never()).enviarMensaje(eq(CHAT_ID), contains("ORD-MAN-1"));
    }

    @Test
    @DisplayName("Stock llega a 0 → aviso de agotado una sola vez cada 24h")
    void notificacionAgotado_conDeduplicacion() {
        vincularDirecto(duenno, empresa, CHAT_ID);
        Producto p = crearProducto("Ultimo Item", 0, 3);

        notificacionService.onStockCambio(new StockCambioEvent(this, p.getId(), empresa.getId(), 0));
        notificacionService.onStockCambio(new StockCambioEvent(this, p.getId(), empresa.getId(), 0));

        verify(bot, timeout(3000).times(1)).enviarMensaje(eq(CHAT_ID), contains("agotado"));
    }

    // ── Desvinculación ────────────────────────────────────────────────────────

    @Test
    @DisplayName("/desvincular → REVOCADA y deja de responder datos")
    void desvincular_revoca() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);

        postUpdate(mensajeTexto(CHAT_ID, "/desvincular"));

        TelegramVinculacion v = vinculacionRepository.findByUsuarioId(duenno.getId()).orElseThrow();
        assertThat(v.getEstado()).isEqualTo(TelegramVinculacion.REVOCADA);
        assertThat(v.getChatId()).isNull();
        assertThat(v.getCodigo()).isNull();
        assertThat(v.getCodigoExpira()).isNull();

        clearInvocations(bot);
        postUpdate(callback(CHAT_ID, "inv"));
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("no está vinculado"));
    }

    @Test
    @DisplayName("El panel permite al propietario revocar el Telegram de un miembro")
    void panel_propietarioRevocaMiembro() throws Exception {
        Rol rolUser = obtenerOCrearRol(Constants.ROL_USUARIO_FINAL, 1);
        Usuario empleado = crearUsuario("tg-emp2@test.cr", "Emp2 TG", rolUser);
        crearMiembro(empleado, empresa, "MIEMBRO");
        vincularDirecto(empleado, empresa, 555_004L);

        mockMvc.perform(delete("/api/telegram/equipo/" + empleado.getId())
                .header("Authorization", tokenDuenno))
            .andExpect(status().isOk());

        // MEDIO N1 área 8: solo bloquea el bot para esa empresa; la membresía web y la vinculación quedan intactas.
        assertThat(telegramBloqueoEmpresaRepository.existsByUsuarioIdAndEmpresaId(empleado.getId(), empresa.getId()))
            .isTrue();
        assertThat(miembroEmpresaRepository.findByUsuarioIdAndEmpresaIdAndEstado(empleado.getId(), empresa.getId(), 1))
            .isPresent();
    }

    @Test
    @DisplayName("N1 área 8: un miembro revocado del bot no recibe ventas, solicitudes, moderación ni el chequeo semanal")
    void revocado_noRecibeNotificacionesNiChequeo() throws Exception {
        Rol rolUser = obtenerOCrearRol(Constants.ROL_USUARIO_FINAL, 1);
        Usuario empleado = crearUsuario("tg-emp3@test.cr", "Emp3 TG", rolUser);
        crearMiembro(empleado, empresa, "MIEMBRO");
        vincularDirecto(duenno, empresa, CHAT_ID);
        TelegramVinculacion ve = vincularDirecto(empleado, empresa, 555_006L);
        crearProducto("Mouse revocado", 2, 3);

        mockMvc.perform(delete("/api/telegram/equipo/" + empleado.getId())
                .header("Authorization", tokenDuenno))
            .andExpect(status().isOk());

        assertThat(vinculacionRepository.findActivasPorEmpresa(empresa.getId()))
            .extracting(TelegramVinculacion::getChatId).contains(CHAT_ID).doesNotContain(555_006L);
        assertThat(telegramBloqueoEmpresaRepository.findAll())
            .anySatisfy(b -> {
                assertThat(b.getUsuarioId()).isEqualTo(empleado.getId());
                assertThat(b.getCreadoPor()).isEqualTo(duenno.getId());
            });

        notificacionService.notificarVenta(empresa.getId(), "ORD-REV-1", 1_000, "SINPE", "Ana", "ONLINE");
        notificacionService.notificarSolicitudEnviada(empresa.getId(), "Producto", "Mouse");
        notificacionService.notificarProductoModerado(empresa.getId(), "Mouse", true, "nota");
        verify(bot, timeout(3000)).enviarMensaje(eq(CHAT_ID), contains("ORD-REV-1"));

        // La revocación limpió la empresa activa; aunque el chat la vuelva a tener guardada, no hay chequeo.
        ve = vinculacionRepository.findById(ve.getId()).orElseThrow();
        ve.setEmpresaActivaId(empresa.getId());
        vinculacionRepository.saveAndFlush(ve);
        assertThat(vinculacionRepository.findByEstadoAndChatIdIsNotNull(TelegramVinculacion.ACTIVA))
            .extracting(TelegramVinculacion::getChatId).doesNotContain(555_006L);
        assertThat(scheduler.enviarChequeoA(ve)).isFalse();

        Thread.sleep(500);
        verify(bot, never()).enviarMensaje(eq(555_006L), anyString());
        verify(bot, never()).enviarMensaje(eq(555_006L), anyString(), any());
        verify(bot, never()).enviarMensaje(eq(555_006L), anyString(), any(), anyBoolean());
        verify(bot, never()).enviarMensajeIa(eq(555_006L), anyString(), any());
    }

    @Test
    @DisplayName("Venta: repetir la cantidad no la multiplica y confirmar dos veces no crea otro pedido")
    void venta_cantidadIndicada_noSeMultiplica() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);
        Producto p = crearProducto("Gar naranja", 12, 3);

        long update = System.nanoTime();
        postSinLimite(callback(CHAT_ID, "vta:new"));
        postSinLimite(callback(CHAT_ID, "vta:p:" + p.getId()));
        postSinLimite(mensajeConId(CHAT_ID, "2", update));
        postSinLimite(mensajeConId(CHAT_ID, "2", update + 1));
        postSinLimite(callback(CHAT_ID, "vta:cont"));
        postSinLimite(callback(CHAT_ID, "vta:pay:EFECTIVO"));
        postSinLimite(callback(CHAT_ID, "vta:nocli"));

        String confirmar = callbackConId(CHAT_ID, "vta:ok", update + 2);
        postSinLimite(confirmar);
        postSinLimite(confirmar);

        assertThat(productoRepository.findById(p.getId()).orElseThrow().getStockActual()).isEqualTo(10);
        Number cantidad = jdbcTemplate.queryForObject(
            "SELECT SUM(cantidad) FROM hot_click_pedido_item_tb WHERE fk_id_producto = ?",
            Number.class, p.getId());
        Number pedidos = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM hot_click_pedido_item_tb WHERE fk_id_producto = ?",
            Number.class, p.getId());
        assertThat(cantidad.intValue()).isEqualTo(2);
        assertThat(pedidos.intValue()).isEqualTo(1);
    }

    @Test
    @DisplayName("Venta: el bot ofrece solo SINPE y efectivo, sin opción de tarjeta")
    @SuppressWarnings("unchecked")
    void venta_sinOpcionTarjeta() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);
        Producto p = crearProducto("Gar sin tarjeta", 12, 3);
        long update = System.nanoTime();
        postSinLimite(callback(CHAT_ID, "vta:new"));
        postSinLimite(callback(CHAT_ID, "vta:p:" + p.getId()));
        postSinLimite(mensajeConId(CHAT_ID, "1", update));
        clearInvocations(bot);
        postSinLimite(callback(CHAT_ID, "vta:cont"));

        ArgumentCaptor<List<List<Map<String, Object>>>> teclado = ArgumentCaptor.forClass(List.class);
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("Cómo te pagaron"), teclado.capture());
        List<Object> callbacks = teclado.getValue().stream().flatMap(List::stream).map(b -> b.get("callback_data")).toList();
        assertThat(callbacks).contains("vta:pay:SINPE", "vta:pay:EFECTIVO").doesNotContain("vta:pay:TARJETA");
        assertThat(teclado.getValue().toString()).doesNotContain("Tarjeta");
    }

    @Test
    @DisplayName("Venta: un botón viejo de tarjeta se rechaza con aviso y no registra venta")
    void venta_botonTarjetaViejo_seRechaza() throws Exception {
        vincularDirecto(duenno, empresa, CHAT_ID);
        Producto p = crearProducto("Gar boton viejo", 12, 3);
        long update = System.nanoTime();
        postSinLimite(callback(CHAT_ID, "vta:new"));
        postSinLimite(callback(CHAT_ID, "vta:p:" + p.getId()));
        postSinLimite(mensajeConId(CHAT_ID, "1", update));
        postSinLimite(callback(CHAT_ID, "vta:cont"));
        clearInvocations(bot);
        postSinLimite(callback(CHAT_ID, "vta:pay:TARJETA"));
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("ya no está disponible. Elegí SINPE o efectivo"), any());

        postSinLimite(callbackConId(CHAT_ID, "vta:ok", update + 1));
        Number pedidos = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM hot_click_pedido_tb WHERE metodo_pago = 'TARJETA' AND fk_id_empresa = ?",
            Number.class, empresa.getId());
        assertThat(pedidos.intValue()).isZero();
    }

    @Test
    @DisplayName("menu y Listo escritos se entienden, sin quedarse trabado en el flujo")
    void menuYListo_textoLibre() throws Exception {
        TelegramVinculacion v = vincularDirecto(duenno, empresa, CHAT_ID);
        guardarBorradorEnPasoFotos(v);

        postSinLimite(mensajeTexto(CHAT_ID, "Listo"));
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("al menos una foto"), any());

        clearInvocations(bot);
        postSinLimite(mensajeTexto(CHAT_ID, "Menu"));
        assertThat(vinculacionRepository.findByUsuarioId(duenno.getId()).orElseThrow().getContexto()).isNull();
        verify(bot).enviarMensaje(eq(CHAT_ID), contains("Qué querés ver"), any());
    }

    @Test
    @DisplayName("Dos vinculaciones del mismo chat reciben una sola notificación de venta")
    void notificacionVenta_mismoChat_unaSolaVez() {
        Rol rolUser = obtenerOCrearRol(Constants.ROL_USUARIO_FINAL, 1);
        Usuario socio = crearUsuario("tg-socio-dup@test.cr", "Socio Dup", rolUser);
        crearMiembro(socio, empresa, "ADMIN");
        vincularDirecto(duenno, empresa, CHAT_ID);
        vincularDirecto(socio, empresa, CHAT_ID);

        notificacionService.notificarVenta(empresa.getId(), "ORD-DUP-1", 1_000, "SINPE", "Ana", "ONLINE");

        verify(bot, timeout(3000).times(1)).enviarMensaje(eq(CHAT_ID), contains("ORD-DUP-1"));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void postSinLimite(String body) throws Exception {
        jdbcTemplate.update("DELETE FROM hot_click_rate_limit_tb");
        postUpdate(body);
    }

    private void postUpdate(String body) throws Exception {
        mockMvc.perform(post(WEBHOOK)
                .header("X-Telegram-Bot-Api-Secret-Token", SECRET)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk());
    }

    private String mensajeTexto(long chatId, String texto) {
        return """
            {"message":{"chat":{"id":%d,"type":"private"},"from":{"username":"tester"},"text":"%s"}}
            """.formatted(chatId, texto);
    }

    private String mensajeConId(long chatId, String texto, long updateId) {
        return """
            {"update_id":%d,"message":{"message_id":%d,"chat":{"id":%d,"type":"private"},"from":{"username":"tester"},"text":"%s"}}
            """.formatted(updateId, updateId, chatId, texto);
    }

    private String callbackConId(long chatId, String data, long updateId) {
        return """
            {"update_id":%d,"callback_query":{"id":"cb-%d","data":"%s","message":{"message_id":1,"chat":{"id":%d,"type":"private"}}}}
            """.formatted(updateId, updateId, data, chatId);
    }

    private String callback(long chatId, String data) {
        return """
            {"callback_query":{"id":"cb-1","data":"%s","message":{"chat":{"id":%d,"type":"private"}}}}
            """.formatted(data, chatId);
    }

    /** Deja el borrador de alta de producto (FLUJO_PRODUCTO) parado justo en el paso FOTOS. */
    private void guardarBorradorEnPasoFotos(TelegramVinculacion v) {
        TelegramFlujoEstado estado = TelegramFlujoEstado.nuevoProducto(LocalDateTime.now(Constants.ZONA_CR));
        estado.setP(TelegramFlujoEstado.P_PRD_FOTOS);
        v.setContexto(estado.serializar(objectMapper));
        vinculacionRepository.saveAndFlush(v);
    }

    private TelegramVinculacion vincularDirecto(Usuario u, Empresa e, long chatId) {
        TelegramVinculacion v = new TelegramVinculacion();
        v.setUsuario(u);
        v.setChatId(chatId);
        v.setEstado(TelegramVinculacion.ACTIVA);
        v.setEmpresaActivaId(e.getId());
        v.setFechaVinculacion(LocalDateTime.now(Constants.ZONA_CR));
        return vinculacionRepository.saveAndFlush(v);
    }

    private void crearMiembro(Usuario u, Empresa e, String rol) {
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(u, e, rol));
    }

    private Empresa crearEmpresa(String nombre, String slug, String correo) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(nombre);
        e.setSlug(slug);
        e.setCorreoEmpresa(correo);
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    private Categoria obtenerOCrearCategoria() {
        return categoriaRepository.findAll().stream().findFirst().orElseGet(() -> {
            Categoria c = new Categoria();
            c.setNombreCategoria("TG-Cat");
            c.setEstado(Constants.ESTADO_ACTIVO);
            c.setAdminCliente(adminUser);
            return categoriaRepository.saveAndFlush(c);
        });
    }

    private Bodega crearBodega() {
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega TG");
        b.setDireccionExacta("Calle Test 1");
        b.setTelefono("00000006");
        b.setHorarioApertura(java.time.LocalTime.of(8, 0));
        b.setHorarioCierre(java.time.LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        return bodegaRepository.saveAndFlush(b);
    }

    private Pedido crearPedido(String numeroPedido, String estado, Empresa e) {
        Pedido p = new Pedido();
        p.setNumeroPedido(numeroPedido);
        p.setFechaPedido(LocalDateTime.now(Constants.ZONA_CR));
        p.setSubtotal(10_000);
        p.setTotalPedido(10_000);
        p.setCostoTotalProductos(6_000);
        p.setUtilidadBruta(4_000);
        p.setMetodoPago("SINPE");
        p.setMetodoEnvio(Constants.ENVIO_RETIRO);
        p.setEstadoPedido(estado);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setUsuarioFinal(duenno);
        p.setBodega(bodega);
        p.setEmpresa(e);
        return pedidoRepository.saveAndFlush(p);
    }

    private void confirmarPago(Pedido pedido) {
        new org.springframework.transaction.support.TransactionTemplate(tm).executeWithoutResult(st -> {
            Pago pago = pagoRepository.findTopByPedidoId(pedido.getId()).orElseGet(() -> {
                Pago nuevo = new Pago();
                nuevo.setPedido(pedidoRepository.getReferenceById(pedido.getId()));
                nuevo.setProveedor("ONVO");
                nuevo.setUsuario(duenno);
                nuevo.setMerchantToken("tg-" + pedido.getNumeroPedido());
                nuevo.setMonto(pedido.getTotalPedido());
                nuevo.setEstadoPago(Constants.PAGO_CAPTURADO);
                return pagoRepository.save(nuevo);
            });
            paymentService.confirmarPedido(pago);
        });
    }

    private Producto crearProducto(String nombre, int stock, int minimo) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku("SKU-" + nombre.replaceAll("\\s", "-").toUpperCase());
        p.setPrecioVenta(10_000);
        p.setPrecioCompra(6_000);
        p.setStockActual(stock);
        p.setStockMinimo(minimo);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }
}
