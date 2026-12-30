package com.hotclick.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.ManualPedidoDTO;
import com.hotclick.exception.PedidoNoDespachableException;
import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.service.pedido.PedidoDetailMapper;
import com.hotclick.service.pedido.PedidoManualFactory;
import com.hotclick.service.pedido.PedidoPagoManualService;
import com.hotclick.service.pedido.PedidoDespachoVerificador;
import com.hotclick.service.payment.PedidoGrupoService;
import com.hotclick.service.pedido.PedidoNotificacionAppender;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("PedidoService — unit tests")
class PedidoServiceTest {

    @Mock private PedidoRepository         pedidoRepository;
    @Mock private NotificacionEmailService  notificacionEmailService;
    @Mock private UsuarioRepository         usuarioRepository;
    @Mock private BodegaRepository          bodegaRepository;
    @Mock private ProductoRepository        productoRepository;
    @Mock private ObjectMapper              objectMapper;
    @Mock private PedidoPagoManualService   pedidoPagoManualService;
    @Mock private PedidoGrupoService        pedidoGrupoService;
    @Mock private com.hotclick.service.payment.StockReservationService stockReservationService;
    @Mock private com.hotclick.service.pedido.PedidoManualEntregaStockService manualEntregaStock;
    @Mock private com.hotclick.service.payment.PaymentUserCancellationService pagoCancelacion;
    @Mock private com.hotclick.security.CompanyScope companyScope; // Seguridad #343: no admin de plataforma

    @Mock private com.hotclick.service.stock.StockMovimientoSupport movimientoStock;
    /** Servicio real sobre el repositorio simulado: la prueba mira las unidades del producto, no solo la llamada. */
    private com.hotclick.service.reembolso.ReembolsoStockService reposicionStock;

    @InjectMocks private PedidoManualFactory         pedidoManualFactory;
    @InjectMocks private PedidoNotificacionAppender  pedidoNotificacionAppender;
    @InjectMocks private PedidoDetailMapper          pedidoDetailMapper;

    private PedidoService service;

    private Usuario  testUser;
    private Bodega   testBodega;
    private Producto testProducto;

    @BeforeEach
    void setUp() {
        service = new PedidoService();
        reposicionStock = new com.hotclick.service.reembolso.ReembolsoStockService(productoRepository, movimientoStock);
        ReflectionTestUtils.setField(service, "pedidoRepository", pedidoRepository);
        ReflectionTestUtils.setField(service, "notificacionEmailService", notificacionEmailService);
        ReflectionTestUtils.setField(service, "pedidoManualFactory", pedidoManualFactory);
        ReflectionTestUtils.setField(service, "pedidoNotificacionAppender", pedidoNotificacionAppender);
        ReflectionTestUtils.setField(service, "pedidoDetailMapper", pedidoDetailMapper);
        ReflectionTestUtils.setField(service, "pedidoPagoManualService", pedidoPagoManualService);
        ReflectionTestUtils.setField(service, "stockReservationService", stockReservationService);
        ReflectionTestUtils.setField(service, "manualEntregaStock", manualEntregaStock);
        ReflectionTestUtils.setField(service, "reposicionStock", reposicionStock);
        ReflectionTestUtils.setField(service, "pagoCancelacion", pagoCancelacion);
        ReflectionTestUtils.setField(service, "despachoVerificador", new PedidoDespachoVerificador(pedidoGrupoService));
        // Por defecto el pedido tiene un Pago CAPTURADO; los tests de "sin pago" lo cambian.
        lenient().when(pedidoGrupoService.pagoDelGrupo(any())).thenReturn(Optional.of(pago(Constants.PAGO_CAPTURADO)));

        testUser = new Usuario();
        testUser.setId(1L);
        testUser.setCorreo("user@hotclick.cr");
        testUser.setNombre("Test User");

        testBodega = new Bodega();
        testBodega.setId(1L);
        testBodega.setNombreBodega("Bodega Central");

        testProducto = new Producto();
        testProducto.setId(10L);
        testProducto.setNombreProducto("Audífonos Pro");
        testProducto.setPrecioVenta(25000);
        testProducto.setPrecioCompra(15000);
        testProducto.setStockActual(5);
        testProducto.setStockReservado(0);
        testProducto.setEstado(Constants.ESTADO_ACTIVO);
    }

    // ── crearPedidoManual ─────────────────────────────────────────────────────

    @Test
    @DisplayName("crearPedidoManual → calcula total correctamente (subtotal + envío)")
    void crearPedidoManual_calculatesTotal() {
        setupManualMocks();

        ManualPedidoDTO dto = buildDto(1, 25000, 2000);
        Pedido result = service.crearPedidoManual(dto, null);

        assertThat(result.getSubtotal()).isEqualTo(25000);
        assertThat(result.getCostoEnvio()).isEqualTo(2000);
        assertThat(result.getTotalPedido()).isEqualTo(27000);
        assertThat(result.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PENDIENTE);
        assertThat(result.getMetodoPago()).isEqualTo("SINPE");
    }

    @Test
    @DisplayName("crearPedidoManual → múltiples items suman correctamente")
    void crearPedidoManual_multipleItems_sumCorrect() {
        Producto p2 = new Producto();
        p2.setId(20L);
        p2.setNombreProducto("Teclado Mecánico");
        p2.setPrecioVenta(15000);
        p2.setPrecioCompra(9000);

        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(testUser));
        when(bodegaRepository.findById(1L)).thenReturn(Optional.of(testBodega));
        when(productoRepository.findAllById(anyList())).thenReturn(List.of(testProducto, p2));
        when(pedidoRepository.save(any())).thenAnswer(inv -> {
            Pedido p = inv.getArgument(0);
            if (p.getId() == null) p.setId(100L);
            return p;
        });

        ManualPedidoDTO dto = new ManualPedidoDTO();
        dto.setUsuarioId(1L);
        dto.setBodegaId(1L);
        dto.setMetodoEnvio(Constants.ENVIO_DOMICILIO);
        dto.setMetodoPago("SINPE");
        dto.setCostoEnvio(2000);

        ManualPedidoDTO.ItemDTO i1 = new ManualPedidoDTO.ItemDTO();
        i1.setProductoId(10L);
        i1.setCantidad(2);
        i1.setPrecioUnitario(25000);

        ManualPedidoDTO.ItemDTO i2 = new ManualPedidoDTO.ItemDTO();
        i2.setProductoId(20L);
        i2.setCantidad(1);
        i2.setPrecioUnitario(15000);

        dto.setItems(List.of(i1, i2));
        Pedido result = service.crearPedidoManual(dto, null);

        // 2×25000 + 1×15000 = 65000 subtotal, + 2000 envío = 67000
        assertThat(result.getSubtotal()).isEqualTo(65000);
        assertThat(result.getTotalPedido()).isEqualTo(67000);
    }

    @Test
    @DisplayName("crearPedidoManual → lanza excepción si usuario no existe")
    void crearPedidoManual_usuarioNoExiste_throws() {
        when(usuarioRepository.findById(999L)).thenReturn(Optional.empty());

        ManualPedidoDTO dto = new ManualPedidoDTO();
        dto.setUsuarioId(999L);
        dto.setBodegaId(1L);
        dto.setMetodoEnvio(Constants.ENVIO_RETIRO);
        dto.setMetodoPago("SINPE");
        dto.setItems(List.of());

        assertThatThrownBy(() -> service.crearPedidoManual(dto, null))
            .isInstanceOf(RuntimeException.class)
            .hasMessageContaining("Cliente no encontrado");
    }

    @Test
    @DisplayName("crearPedidoManual → lanza excepción si producto no existe")
    void crearPedidoManual_productoNoExiste_throws() {
        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(testUser));
        when(bodegaRepository.findById(1L)).thenReturn(Optional.of(testBodega));
        when(productoRepository.findAllById(anyList())).thenReturn(List.of());

        ManualPedidoDTO.ItemDTO item = new ManualPedidoDTO.ItemDTO();
        item.setProductoId(99L);
        item.setCantidad(1);
        item.setPrecioUnitario(5000);

        ManualPedidoDTO dto = new ManualPedidoDTO();
        dto.setUsuarioId(1L);
        dto.setBodegaId(1L);
        dto.setMetodoEnvio(Constants.ENVIO_RETIRO);
        dto.setMetodoPago("SINPE");
        dto.setItems(List.of(item));

        assertThatThrownBy(() -> service.crearPedidoManual(dto, null))
            .isInstanceOf(RuntimeException.class)
            .hasMessageContaining("Producto no encontrado");
    }

    // ── cambiarEstado ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("cambiarEstado → actualiza estadoPedido, sin email si no hay nota")
    void cambiarEstado_sinNota_noEnviaEmail() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        Pedido result = service.cambiarEstado(1L, Constants.PEDIDO_ENVIADO, null);

        assertThat(result.getEstadoPedido()).isEqualTo(Constants.PEDIDO_ENVIADO);
        verify(notificacionEmailService, never()).enviarSeguimientoEstado(any(), any());
    }

    @Test
    @DisplayName("P-07: marcar ENTREGADO dos veces descuenta stock una sola vez (la segunda no transiciona)")
    void p07EntregadoDosVecesDescuentaUnaVez() {
        Pedido pedido = buildPedido(Constants.PEDIDO_ENVIADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        service.cambiarEstado(1L, Constants.PEDIDO_ENTREGADO, null);
        service.cambiarEstado(1L, Constants.PEDIDO_ENTREGADO, null);

        verify(manualEntregaStock, org.mockito.Mockito.times(1)).descontarSiCorresponde(any(), eq(pedido), any());
    }

    @Test
    @DisplayName("S-013: pasar a ENTREGADO llena fecha_entrega_real con la fecha de hoy (CR)")
    void entregadoLlenaFechaEntregaReal() {
        Pedido pedido = buildPedido(Constants.PEDIDO_ENVIADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        service.cambiarEstado(1L, Constants.PEDIDO_ENTREGADO, null);

        assertThat(pedido.getFechaEntregaReal()).isEqualTo(java.time.LocalDate.now(Constants.ZONA_CR));
    }

    @Test
    @DisplayName("S-013: otros estados no tocan fecha_entrega_real; una fecha previa no se pisa")
    void fechaEntregaRealSoloAlEntregarYSinPisar() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        service.cambiarEstado(1L, Constants.PEDIDO_ENVIADO, null);
        assertThat(pedido.getFechaEntregaReal()).isNull();

        java.time.LocalDate previa = java.time.LocalDate.of(2026, 1, 15);
        pedido.setFechaEntregaReal(previa);
        service.cambiarEstado(1L, Constants.PEDIDO_ENTREGADO, null);
        assertThat(pedido.getFechaEntregaReal()).isEqualTo(previa);
    }

    @Test
    @DisplayName("S-050: ENVIADO → COMPLETADO llena fecha_entrega_real y la garantía cuenta desde el cierre, no desde la compra")
    void enviadoACompletadoLlenaFechaEntregaReal() {
        // Forma real del pedido 329 de la simulación: pagado con tarjeta días antes, sin fecha de envío ni de entrega.
        Pedido pedido = buildPedido(Constants.PEDIDO_ENVIADO);
        pedido.setMetodoPago("TARJETA");
        pedido.setFechaPedido(java.time.LocalDateTime.now(Constants.ZONA_CR).minusDays(12));
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        Pedido result = service.cambiarEstado(1L, Constants.PEDIDO_COMPLETADO, null);

        java.time.LocalDate hoy = java.time.LocalDate.now(Constants.ZONA_CR);
        assertThat(result.getEstadoPedido()).isEqualTo(Constants.PEDIDO_COMPLETADO);
        assertThat(result.getFechaEntregaReal()).isEqualTo(hoy);
        assertThat(com.hotclick.service.garantia.GarantiaPlazo.fechaBase(result)).isEqualTo(hoy);
    }

    @Test
    @DisplayName("S-050: ENTREGADO → COMPLETADO conserva la fecha de entrega ya registrada")
    void entregadoACompletadoNoPisaFecha() {
        Pedido pedido = buildPedido(Constants.PEDIDO_ENTREGADO);
        java.time.LocalDate entrega = java.time.LocalDate.now(Constants.ZONA_CR).minusDays(4);
        pedido.setFechaEntregaReal(entrega);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        service.cambiarEstado(1L, Constants.PEDIDO_COMPLETADO, null);

        assertThat(pedido.getFechaEntregaReal()).isEqualTo(entrega);
    }

    @Test
    @DisplayName("cambiarEstado → con nota envía email de seguimiento")
    @SuppressWarnings("unchecked")
    void cambiarEstado_conNota_enviaEmail() throws Exception {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);
        when(objectMapper.readValue(anyString(), any(TypeReference.class)))
            .thenReturn(new ArrayList<>());
        when(objectMapper.writeValueAsString(any())).thenReturn("[]");

        service.cambiarEstado(1L, Constants.PEDIDO_ENVIADO, "Tu pedido va en camino");

        verify(notificacionEmailService)
            .enviarSeguimientoEstado(any(Pedido.class), eq("Tu pedido va en camino"));
    }

    @Test
    @DisplayName("cambiarEstado → lanza excepción si pedido no existe")
    void cambiarEstado_pedidoNoExiste_throws() {
        when(pedidoRepository.findByIdForUpdate(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.cambiarEstado(999L, Constants.PEDIDO_CANCELADO, null))
            .isInstanceOf(RuntimeException.class)
            .hasMessageContaining("no encontrado");
    }

    // ── buscarPorId ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("buscarPorId → lanza excepción si no existe")
    void buscarPorId_noExiste_throws() {
        when(pedidoRepository.findByIdWithDetails(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.buscarPorId(999L))
            .isInstanceOf(RuntimeException.class)
            .hasMessageContaining("no encontrado");
    }

    // ── asignarGuia ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("asignarGuia → establece guía, URL tracking, estado ENVIADO y envía email")
    void asignarGuia_setsTrackingAndSendsEmail() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        Pedido result = service.asignarGuia(1L, "CR123456789CR");

        assertThat(result.getNumeroGuia()).isEqualTo("CR123456789CR");
        assertThat(result.getUrlTracking()).contains("CR123456789CR");
        assertThat(result.getEstadoPedido()).isEqualTo(Constants.PEDIDO_ENVIADO);
        verify(notificacionEmailService).enviarNotificacionGuia(any(Pedido.class));
    }

    @Test
    @DisplayName("asignarGuia → el email recibe el paquete con su compra («Paquete X de N»)")
    void asignarGuia_emailRecibeCompraDelPaquete() {
        Compra compra = new Compra();
        compra.setNumeroCompra("ORD-10482");
        compra.setCantidadPaquetes(3);
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        pedido.setCompra(compra);
        pedido.setNumeroPaquete(2);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        service.asignarGuia(1L, "RR123456789CR");

        verify(notificacionEmailService).enviarNotificacionGuia(argThat(p ->
            "ORD-10482".equals(p.getNumeroCompra()) && Integer.valueOf(3).equals(p.getCantidadPaquetes())
                && Integer.valueOf(2).equals(p.getNumeroPaquete())));
    }

    @Test
    @DisplayName("asignarGuia → rechaza guías que podrían romper el enlace del correo, sin tocar el pedido")
    void asignarGuia_rechazaCaracteresFueraDelPatron() {
        assertThatThrownBy(() -> service.asignarGuia(1L, "x' onclick='alert(1)"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("guía no válido");
        verify(pedidoRepository, never()).save(any());
        verify(notificacionEmailService, never()).enviarNotificacionGuia(any());
    }

    @Test
    @DisplayName("asignarGuia → normaliza espacios y minúsculas")
    void asignarGuia_normalizaLaGuia() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        service.asignarGuia(1L, "  rr123456789cr ");

        assertThat(pedido.getNumeroGuia()).isEqualTo("RR123456789CR");
        assertThat(pedido.getUrlTracking()).endsWith("?codigo=RR123456789CR");
    }

    @Test
    @DisplayName("N-021: procesarEnvio rechaza una guía con formato inválido, sin tocar el pedido ni armar el enlace")
    void procesarEnvio_rechazaGuiaInvalida() {
        assertThatThrownBy(() -> service.procesarEnvio(1L, "hola que tal", null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("guía no válido");
        verify(pedidoRepository, never()).save(any());
        verify(notificacionEmailService, never()).enviarNotificacionGuia(any());
    }

    @Test
    @DisplayName("N-021: procesarEnvio normaliza la guía y arma el enlace de rastreo con ella")
    void procesarEnvio_guiaValidaArmaEnlace() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        service.procesarEnvio(1L, " rr123456789cr ", null);

        assertThat(pedido.getNumeroGuia()).isEqualTo("RR123456789CR");
        assertThat(pedido.getUrlTracking()).endsWith("?codigo=RR123456789CR");
    }

    @Test
    @DisplayName("N-030: asignarGuia a un retiro en tienda se rechaza sin guardar ni notificar")
    void asignarGuia_retiroEnTiendaSeRechaza() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        pedido.setMetodoEnvio(Constants.ENVIO_RETIRO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));

        assertThatThrownBy(() -> service.asignarGuia(1L, "RR123456789CR"))
            .isInstanceOf(PedidoNoDespachableException.class)
            .hasMessage(PedidoService.MENSAJE_RETIRO_SIN_GUIA);
        assertThat(pedido.getNumeroGuia()).isNull();
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        verify(pedidoRepository, never()).save(any());
        verify(notificacionEmailService, never()).enviarNotificacionGuia(any());
    }

    @Test
    @DisplayName("N-030: procesarEnvio a un pedido RETIRO se rechaza sin guardar ni notificar")
    void procesarEnvio_retiroSeRechaza() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        pedido.setMetodoEnvio("retiro");
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));

        assertThatThrownBy(() -> service.procesarEnvio(1L, "RR123456789CR", null))
            .isInstanceOf(PedidoNoDespachableException.class);
        verify(pedidoRepository, never()).save(any());
        verify(notificacionEmailService, never()).enviarNotificacionGuia(any());
    }

    @Test
    @DisplayName("N-030 (H-4): un pedido EN_TIENDA (autoservicio) tampoco recibe guía")
    void asignarGuia_enTiendaSeRechaza() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        pedido.setMetodoEnvio("EN_TIENDA");
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));

        assertThatThrownBy(() -> service.asignarGuia(1L, "RR123456789CR"))
            .isInstanceOf(PedidoNoDespachableException.class);
        verify(pedidoRepository, never()).save(any());
    }

    @Test
    @DisplayName("N-030: un envío a domicilio sí recibe guía")
    void asignarGuia_domicilioSigueFuncionando() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        pedido.setMetodoEnvio("DOMICILIO");
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        service.asignarGuia(1L, "RR123456789CR");

        verify(notificacionEmailService).enviarNotificacionGuia(any(Pedido.class));
    }

    // ── listarPorUsuario ──────────────────────────────────────────────────────

    @Test
    @DisplayName("listarPorUsuario → lee la página del comprador y precarga los items de esos pedidos")
    void listarPorUsuario_precargaItemsDeLaPagina() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        var pageable = org.springframework.data.domain.PageRequest.of(0, 20);
        when(pedidoRepository.findPaginaDelComprador(1L, pageable))
            .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(pedido), pageable, 1));

        var pagina = service.listarPorUsuario(1L, pageable);

        assertThat(pagina.getContent()).containsExactly(pedido);
        verify(pedidoRepository).cargarItemsDe(List.of(1L));
    }

    @Test
    @DisplayName("listarPorUsuario → página vacía no dispara la carga de items")
    void listarPorUsuario_vacia_noCargaItems() {
        var pageable = org.springframework.data.domain.PageRequest.of(0, 20);
        when(pedidoRepository.findPaginaDelComprador(1L, pageable))
            .thenReturn(org.springframework.data.domain.Page.empty(pageable));

        service.listarPorUsuario(1L, pageable);

        verify(pedidoRepository, never()).cargarItemsDe(any());
    }

    // ── procesarEnvio ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("procesarEnvio → costo igual al cobrado: ok, estado ENVIADO y costo registrado intacto")
    void procesarEnvio_costoIgualAlCobrado_ok() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        pedido.setCostoEnvio(3500);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        service.procesarEnvio(1L, "GU987654321", 3500);

        assertThat(pedido.getCostoEnvio()).isEqualTo(3500);
        assertThat(pedido.getNumeroGuia()).isEqualTo("GU987654321");
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_ENVIADO);
    }

    @Test
    @DisplayName("procesarEnvio → sin costo informado: ok y costo registrado intacto")
    void procesarEnvio_sinCosto_ok() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        pedido.setCostoEnvio(2000);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        service.procesarEnvio(1L, "GU1", null);

        assertThat(pedido.getCostoEnvio()).isEqualTo(2000);
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_ENVIADO);
    }

    @Test
    @DisplayName("procesarEnvio → costo menor al cobrado no cambia el costo registrado")
    void procesarEnvio_costoMenor_noReemplazaElCobrado() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        pedido.setCostoEnvio(3500);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        service.procesarEnvio(1L, "GU1", 1000);

        assertThat(pedido.getCostoEnvio()).isEqualTo(3500);
    }

    @ParameterizedTest(name = "procesarEnvio con costo {0} y cobrado {1} → rechaza sin guardar")
    @CsvSource({"-1,3500", "-5000,0", "3501,3500", "1,0", "9999999,3500"})
    void procesarEnvio_costoInvalido_rechaza(int informado, int cobrado) {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        pedido.setCostoEnvio(cobrado);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));

        assertThatThrownBy(() -> service.procesarEnvio(1L, "GU1", informado))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(pedido.getCostoEnvio()).isEqualTo(cobrado);
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        verify(pedidoRepository, never()).save(any());
    }

    // ── despacho sin pago confirmado (BUG-02) ─────────────────────────────────

    @ParameterizedTest(name = "asignarGuia rechaza {0}")
    @ValueSource(strings = {"PENDIENTE", "PENDIENTE_COMPROBANTE", "PENDIENTE_APROBACION"})
    @NullAndEmptySource
    @DisplayName("asignarGuia → 409 si el pago no está confirmado; no guarda ni avisa al cliente")
    void asignarGuia_sinPagoConfirmado_rechaza(String estado) {
        Pedido pedido = buildPedido(estado);
        sinPagoCapturado();
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));

        assertThatThrownBy(() -> service.asignarGuia(1L, "RR123456789CR"))
            .isInstanceOf(PedidoNoDespachableException.class)
            .hasMessageContaining("pago")
            .hasMessageContaining("no está confirmado");

        assertThat(pedido.getEstadoPedido()).isEqualTo(estado);
        assertThat(pedido.getNumeroGuia()).isNull();
        verify(pedidoRepository, never()).save(any());
        verify(notificacionEmailService, never()).enviarNotificacionGuia(any());
    }

    @Test
    @DisplayName("asignarGuia → 409 si el pedido está cancelado")
    void asignarGuia_cancelado_rechaza() {
        Pedido pedido = buildPedido(Constants.PEDIDO_CANCELADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));

        assertThatThrownBy(() -> service.asignarGuia(1L, "RR123456789CR"))
            .isInstanceOf(PedidoNoDespachableException.class)
            .hasMessageContaining("cancelado");
        verify(pedidoRepository, never()).save(any());
    }

    @ParameterizedTest(name = "asignarGuia acepta {0}")
    @ValueSource(strings = {"PAGADO", "EN_PREPARACION", "LISTO_RETIRO", "ENVIADO"})
    @DisplayName("asignarGuia → con pago confirmado (o corrigiendo la guía de un ENVIADO) sigue igual")
    void asignarGuia_pagoConfirmado_acepta(String estado) {
        Pedido pedido = buildPedido(estado);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        Pedido result = service.asignarGuia(1L, "RR123456789CR");

        assertThat(result.getEstadoPedido()).isEqualTo(Constants.PEDIDO_ENVIADO);
        verify(notificacionEmailService).enviarNotificacionGuia(pedido);
    }

    @Test
    @DisplayName("procesarEnvio → 409 para SINPE/efectivo sin comprobante")
    void procesarEnvio_sinPagoConfirmado_rechaza() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PENDIENTE_COMPROBANTE);
        sinPagoCapturado();
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));

        assertThatThrownBy(() -> service.procesarEnvio(1L, "GU987654321", 3500))
            .isInstanceOf(PedidoNoDespachableException.class);
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PENDIENTE_COMPROBANTE);
        verify(pedidoRepository, never()).save(any());
        verify(notificacionEmailService, never()).enviarNotificacionGuia(any());
    }

    @ParameterizedTest(name = "cambiarEstado a {0} desde PENDIENTE se rechaza")
    @ValueSource(strings = {"ENVIADO", "enviado", " ENVIADO "})
    @DisplayName("cambiarEstado → no permite pasar a ENVIADO sin pago confirmado")
    void cambiarEstado_aEnviadoSinPago_rechaza(String nuevoEstado) {
        Pedido pedido = buildPedido(Constants.PEDIDO_PENDIENTE);
        sinPagoCapturado();
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));

        assertThatThrownBy(() -> service.cambiarEstado(1L, nuevoEstado, null))
            .isInstanceOf(PedidoNoDespachableException.class);
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PENDIENTE);
        verify(pedidoRepository, never()).save(any());
    }

    @Test
    @DisplayName("cambiarEstado → PAGADO desde pendiente delega en la confirmación manual con la referencia (SEC-05)")
    void cambiarEstado_confirmarPago_delegaConReferencia() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PENDIENTE);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        assertThat(service.cambiarEstado(1L, " pagado ", null, "SINPE 123456").getEstadoPedido())
            .isEqualTo(Constants.PEDIDO_PAGADO);
        verify(pedidoPagoManualService).confirmar(pedido, Constants.PEDIDO_PENDIENTE, "SINPE 123456");
    }

    @Test
    @DisplayName("cambiarEstado → si la confirmación manual rechaza, el pedido no cambia ni se guarda")
    void cambiarEstado_confirmarPagoRechazado_sinCambios() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PENDIENTE);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        doThrow(new IllegalArgumentException(PedidoPagoManualService.MENSAJE_REFERENCIA_REQUERIDA))
            .when(pedidoPagoManualService).confirmar(any(), any(), any());

        assertThatThrownBy(() -> service.cambiarEstado(1L, Constants.PEDIDO_PAGADO, null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(PedidoPagoManualService.MENSAJE_REFERENCIA_REQUERIDA);
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PENDIENTE);
        verify(pedidoRepository, never()).save(any());
    }

    @Test
    @DisplayName("cambiarEstado → PAGADO cuando ya está PAGADO es idempotente y no vuelve a confirmar")
    void cambiarEstado_pagadoIdempotente() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));

        service.cambiarEstado(1L, Constants.PEDIDO_PAGADO, null);
        verifyNoInteractions(pedidoPagoManualService);
        verify(pedidoRepository, never()).save(any());
    }

    @ParameterizedTest(name = "cambiarEstado → ENTREGADO sin pago se rechaza: {0} + {1} (SEC-06 / QA-B02-2)")
    @CsvSource({"ONVO,ENVIO_A_DOMICILIO", "ONVO,RETIRO_EN_TIENDA", "SINPE,RETIRO_EN_TIENDA", "EFECTIVO,ENVIO_A_DOMICILIO",
        "CONTRA_ENTREGA,RETIRO_EN_TIENDA"})
    void cambiarEstado_entregadoSinPago_rechaza(String metodo, String envio) {
        Pedido pedido = buildPedido(Constants.PEDIDO_PENDIENTE_COMPROBANTE);
        pedido.setMetodoPago(metodo);
        pedido.setMetodoEnvio(envio);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));

        assertThatThrownBy(() -> service.cambiarEstado(1L, Constants.PEDIDO_ENTREGADO, null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("primero hay que confirmar el pago");
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PENDIENTE_COMPROBANTE);
        verify(pedidoRepository, never()).save(any());
        verifyNoInteractions(pedidoPagoManualService);
    }

    @Test
    @DisplayName("cambiarEstado → efectivo + retiro en tienda pasa a ENTREGADO sin PAGADO previo y registra el cobro")
    void cambiarEstado_efectivoRetiro_entregadoRegistraCobro() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PENDIENTE_COMPROBANTE);
        pedido.setMetodoPago("EFECTIVO");
        pedido.setMetodoEnvio(Constants.ENVIO_RETIRO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);

        assertThat(service.cambiarEstado(1L, Constants.PEDIDO_ENTREGADO, null).getEstadoPedido())
            .isEqualTo(Constants.PEDIDO_ENTREGADO);
        verify(pedidoPagoManualService).confirmarCobroAlRetirar(pedido, Constants.PEDIDO_PENDIENTE_COMPROBANTE, null);
    }

    // ── SEC-09: el despacho mira el Pago, no el estado del pedido ─────────────

    @ParameterizedTest(name = "SEC-09: pedido en {0} con Pago {1} → asignarGuia 409")
    @CsvSource({"PAGADO,PENDIENTE", "EN_PREPARACION,PENDIENTE", "LISTO_RETIRO,FALLIDO", "PAGADO,CANCELADO", "PAGADO,"})
    void sec09_estadoForzadoSinPagoCapturado_noDespacha(String estado, String estadoPago) {
        Pedido pedido = buildPedido(estado);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoGrupoService.pagoDelGrupo(any()))
            .thenReturn(estadoPago == null ? Optional.empty() : Optional.of(pago(estadoPago)));

        assertThatThrownBy(() -> service.asignarGuia(1L, "RR1"))
            .isInstanceOf(PedidoNoDespachableException.class);
        assertThatThrownBy(() -> service.procesarEnvio(1L, "RR1", null))
            .isInstanceOf(PedidoNoDespachableException.class);
        assertThatThrownBy(() -> service.cambiarEstado(1L, Constants.PEDIDO_ENVIADO, null))
            .isInstanceOf(PedidoNoDespachableException.class);
        assertThat(pedido.getEstadoPedido()).isEqualTo(estado);
        verify(pedidoRepository, never()).save(any());
        verify(notificacionEmailService, never()).enviarNotificacionGuia(any());
    }

    @Test
    @DisplayName("SEC-09: ENTREGADO desde PAGADO sin Pago capturado → 409")
    void sec09_entregadoSinPagoCapturado() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        sinPagoCapturado();

        assertThatThrownBy(() -> service.cambiarEstado(1L, Constants.PEDIDO_ENTREGADO, null))
            .isInstanceOf(PedidoNoDespachableException.class);
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
    }

    @Test
    @DisplayName("SEC-09: corregir la guía de un ENVIADO no vuelve a exigir el pago")
    void sec09_corregirGuiaEnviado() {
        Pedido pedido = buildPedido(Constants.PEDIDO_ENVIADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);
        sinPagoCapturado();

        assertThat(service.asignarGuia(1L, "RR9").getNumeroGuia()).isEqualTo("RR9");
    }

    @Test
    @DisplayName("SEC-06: guía sobre un ENTREGADO/COMPLETADO pagado → 400 (no vuelve a ENVIADO)")
    void sec06_guiaDesdeEntregado_400() {
        Pedido pedido = buildPedido(Constants.PEDIDO_ENTREGADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));

        assertThatThrownBy(() -> service.asignarGuia(1L, "RR1")).isInstanceOf(IllegalArgumentException.class);
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_ENTREGADO);
    }

    @Test
    @DisplayName("SEC-09: PAGADO → PAGADO sin pago verificado (dato viejo) pide confirmar con referencia")
    void sec09_pagadoSinVerificar_confirma() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);
        when(pedidoGrupoService.pagoDelGrupo(any())).thenReturn(Optional.empty());

        service.cambiarEstado(1L, Constants.PEDIDO_PAGADO, null, "ref 1");
        verify(pedidoPagoManualService).confirmar(pedido, Constants.PEDIDO_PAGADO, "ref 1");
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static Pago pago(String estado) {
        Pago p = new Pago();
        p.setEstadoPago(estado);
        p.setProveedor(Constants.PROVEEDOR_SINPE);
        return p;
    }

    private void sinPagoCapturado() {
        lenient().when(pedidoGrupoService.pagoDelGrupo(any())).thenReturn(Optional.of(pago(Constants.PAGO_PENDIENTE)));
    }

    private void setupManualMocks() {
        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(testUser));
        when(bodegaRepository.findById(1L)).thenReturn(Optional.of(testBodega));
        when(productoRepository.findAllById(anyList())).thenReturn(List.of(testProducto));
        when(pedidoRepository.save(any())).thenAnswer(inv -> {
            Pedido p = inv.getArgument(0);
            if (p.getId() == null) p.setId(100L);
            return p;
        });
    }

    private ManualPedidoDTO buildDto(int cantidad, int precio, int envio) {
        ManualPedidoDTO dto = new ManualPedidoDTO();
        dto.setUsuarioId(1L);
        dto.setBodegaId(1L);
        dto.setMetodoEnvio(Constants.ENVIO_DOMICILIO);
        dto.setMetodoPago("SINPE");
        dto.setCostoEnvio(envio);

        ManualPedidoDTO.ItemDTO item = new ManualPedidoDTO.ItemDTO();
        item.setProductoId(10L);
        item.setCantidad(cantidad);
        item.setPrecioUnitario(precio);
        dto.setItems(List.of(item));
        return dto;
    }

    private Pedido buildPedido(String estado) {
        Pedido p = new Pedido();
        p.setId(1L);
        p.setNumeroPedido("ORD-TEST-001");
        p.setEstadoPedido(estado);
        p.setUsuarioFinal(testUser);
        p.setBodega(testBodega);
        p.setCostoEnvio(0);
        p.setItems(new ArrayList<>());
        return p;
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"PENDIENTE", "PENDIENTE_COMPROBANTE", "PENDIENTE_APROBACION"})
    @DisplayName("CMP-1 | cancelar un pedido sin pagar libera su reserva de stock")
    void cancelarSinPagarLiberaReserva(String estado) {
        Pedido pedido = buildPedido(estado);
        pedido.setStockReservadoEn(java.time.LocalDateTime.now());
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        service.cambiarEstado(1L, Constants.PEDIDO_CANCELADO, null);
        // fix2: un solo lock de productos ordenado (solo ESTE pedido), no liberarReservas por línea.
        verify(stockReservationService).liberarReservasDeGrupoBloqueado(List.of(pedido));
        verify(stockReservationService, never()).liberarReservas(any());
    }

    private Pedido pedidoConDosUnidades(String estado, boolean consumioStock) {
        Pedido pedido = buildPedido(estado);
        PedidoItem item = new PedidoItem();
        item.setProducto(testProducto);
        item.setCantidad(2);
        pedido.getItems().add(item);
        com.hotclick.model.Empresa empresa = new com.hotclick.model.Empresa();
        empresa.setId(3L);
        pedido.setEmpresa(empresa);
        if (consumioStock) pedido.setStockDescontadoEn(java.time.LocalDateTime.now());
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        return pedido;
    }

    @ParameterizedTest
    @ValueSource(strings = {"PAGADO", "CONFIRMADO", "PREPARANDO"})
    @DisplayName("F3b-012 | cancelar un pedido pagado devuelve sus unidades una sola vez, aunque después se reembolse")
    void cancelarPagadoDevuelveStock(String estado) {
        Pedido pedido = pedidoConDosUnidades(estado, true);
        when(productoRepository.findAllByIdsAndEmpresaForUpdate(List.of(10L), 3L)).thenReturn(List.of(testProducto));
        when(movimientoStock.buildMovimiento(any(), any(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), any(), any()))
            .thenReturn(new MovimientoStock());

        service.cambiarEstado(1L, Constants.PEDIDO_CANCELADO, null);

        assertThat(testProducto.getStockActual()).isEqualTo(7);
        assertThat(pedido.getStockRepuestoEn()).isNotNull();
        verify(movimientoStock).guardarLote(argThat(lote -> lote.size() == 1
            && lote.get(0).getNotas().equals("Cancelación del pedido ORD-TEST-001")));
        verify(stockReservationService, never()).liberarReservasDeGrupoBloqueado(any());

        assertThat(reposicionStock.reponerSiCorresponde(this, pedido, "reembolso")).isFalse();
        assertThat(testProducto.getStockActual()).isEqualTo(7);
    }

    @Test
    @DisplayName("F3b-012 | si el pedido nunca descontó stock, o seguía sin pagar, cancelar no suma unidades")
    void cancelarSinConsumoNoSumaStock() {
        pedidoConDosUnidades(Constants.PEDIDO_PAGADO, false);
        service.cambiarEstado(1L, Constants.PEDIDO_CANCELADO, null);
        pedidoConDosUnidades(Constants.PEDIDO_PENDIENTE, false);
        service.cambiarEstado(1L, Constants.PEDIDO_CANCELADO, null);
        assertThat(testProducto.getStockActual()).isEqualTo(5);
        verify(movimientoStock, never()).guardarLote(any());
    }

    @Test
    @DisplayName("CMP-1 | cancelar un pedido ya cancelado no libera dos veces")
    void cancelarDosVecesNoLibera() {
        Pedido pedido = buildPedido(Constants.PEDIDO_CANCELADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        lenient().when(pedidoRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        try { service.cambiarEstado(1L, Constants.PEDIDO_CANCELADO, null); } catch (RuntimeException ignored) { }
        verify(stockReservationService, never()).liberarReservasDeGrupoBloqueado(any());
    }

    @Test
    @DisplayName("QA5 MEDIO | mismo estado con nota: sin transición, sin guardar, sin correo ni nota")
    void mismoEstadoConNotaNoRepiteEfectos() {
        Pedido pedido = buildPedido("PREPARANDO");
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        Pedido r = service.cambiarEstado(1L, "PREPARANDO", "Tu pedido se está preparando");
        assertThat(r.getEstadoPedido()).isEqualTo("PREPARANDO");
        verify(pedidoRepository, never()).save(any());
        verify(notificacionEmailService, never()).enviarSeguimientoEstado(any(), any());
        verify(stockReservationService, never()).liberarReservasDeGrupoBloqueado(any());
    }

    @Test
    @DisplayName("BAJO-05 | cancelar un cancelado → PedidoYaCanceladoException; ni stock, ni correo")
    void cancelarCanceladoConNotaNoRepiteEfectos() {
        Pedido pedido = buildPedido(Constants.PEDIDO_CANCELADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> service.cambiarEstado(1L, Constants.PEDIDO_CANCELADO, "Cancelado por la tienda"))
            .isInstanceOf(com.hotclick.exception.PedidoYaCanceladoException.class)
            .hasMessage("Este pedido ya está cancelado.");
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_CANCELADO);
        verify(pedidoRepository, never()).save(any());
        verify(stockReservationService, never()).liberarReservasDeGrupoBloqueado(any());
        verify(notificacionEmailService, never()).enviarSeguimientoEstado(any(), any());
    }

    @Test
    @DisplayName("QA5 MEDIO | el cambio de estado bloquea la fila (FOR UPDATE), no lee sin lock")
    void cambiarEstadoUsaLock() {
        Pedido pedido = buildPedido("PREPARANDO");
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        service.cambiarEstado(1L, "PREPARANDO", null);
        verify(pedidoRepository).findByIdForUpdate(1L);
        verify(pedidoRepository, never()).findById(any());
    }

    @Test
    @DisplayName("Asignar guía y procesar envío bloquean la fila (FOR UPDATE), igual que la cancelación")
    void despacharUsaLock() {
        Pedido pedido = buildPedido(Constants.PEDIDO_PAGADO);
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.save(any())).thenReturn(pedido);
        service.asignarGuia(1L, "RR123456789CR");
        service.procesarEnvio(1L, "RR123456789CR", null);
        verify(pedidoRepository, org.mockito.Mockito.times(2)).findByIdForUpdate(1L);
        verify(pedidoRepository, never()).findById(any());
    }

    @Test
    @DisplayName("Regla del dueño: un pedido ENVIADO ya no se cancela ni devuelve stock")
    void enviadoNoSeCancela() {
        Pedido pedido = buildPedido(Constants.PEDIDO_ENVIADO);
        pedido.setStockDescontadoEn(java.time.LocalDateTime.now());
        when(pedidoRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pedido));
        assertThatThrownBy(() -> service.cambiarEstado(1L, Constants.PEDIDO_CANCELADO, null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_ENVIADO);
        assertThat(pedido.getStockRepuestoEn()).isNull();
        verify(pedidoRepository, never()).save(any());
        verify(movimientoStock, never()).guardarLote(any());
    }
}
