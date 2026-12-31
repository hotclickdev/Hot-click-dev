package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.PedidoReembolso;
import com.hotclick.model.Producto;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoReembolsoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.OnvoService.OnvoReembolso;
import com.hotclick.service.reembolso.ReembolsoOnvoService;
import com.hotclick.service.reembolso.ReembolsoOnvoService.ReembolsoException;
import com.hotclick.service.reembolso.ReembolsoOnvoService.ResolucionManual;
import com.hotclick.service.reembolso.ReembolsoOnvoService.WebhookResultado;
import com.hotclick.service.wallet.WalletCreditService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Reembolso con varios hilos sobre una base real (H2) y transacciones reales. Las pruebas unitarias simulan el bloqueo
 * con un candado de Java; acá se comprueba el FOR UPDATE y la relectura de los servicios. Límite: H2 no es Postgres.
 * El proveedor de pagos es un doble con estado: suma lo devuelto y lo informa en el cobro.
 */
@DisplayName("Reembolso con varios hilos: se pide una vez y los efectos se aplican una vez")
class ReembolsoConcurrenteTest extends BaseIntegrationTest {

    private static final int HILOS = 6;
    private static final int STOCK = 5;
    private static final int CANTIDAD = 2;
    private static final int TOTAL_PEDIDO = 10_000;
    private static final long CENTIMOS = 100L;
    private static final String SESION = "cs_test_reembolso_conc";
    private static final String INTENT = "pi_test_reembolso_conc";

    @MockitoBean private OnvoService onvoService;
    @MockitoBean private WalletCreditService walletCredit;

    @Autowired private ReembolsoOnvoService service;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private PagoRepository pagoRepository;
    @Autowired private PedidoReembolsoRepository reembolsoRepository;

    private final List<Long> pedidosAlProveedor = new CopyOnWriteArrayList<>();
    private final AtomicLong devuelto = new AtomicLong();
    private volatile String estadoDelRefund = "succeeded";
    private volatile long totalCobrado;

    private Empresa empresa;
    private Bodega bodega;
    private Categoria categoria;

    @BeforeEach
    void datos() {
        Empresa e = new Empresa();
        e.setNombreEmpresa("Reembolso Paralelo");
        e.setSlug("reembolso-paralelo");
        e.setCorreoEmpresa("reembolso-paralelo@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(e);
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega RP");
        b.setDireccionExacta("Calle 1");
        b.setTelefono("00000012");
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegaRepository.saveAndFlush(b);
        Categoria c = new Categoria();
        c.setNombreCategoria("Cat-RP");
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(c);

        when(onvoService.reembolsable(anyString())).thenReturn(true);
        doReturn(Map.of("id", SESION, "paymentIntentId", INTENT)).when(onvoService).obtenerCheckoutSession(SESION);
        doAnswer(inv -> cobroActual()).when(onvoService).obtenerPaymentIntent(INTENT);
        when(onvoService.crearReembolso(anyString(), anyString(), anyString(), anyLong())).thenAnswer(inv -> {
            long centimos = inv.getArgument(3);
            pedidosAlProveedor.add(centimos);
            Thread.sleep(150); // ensancha la ventana: los demás hilos llegan con este pedido en vuelo
            devuelto.addAndGet(centimos);
            return new OnvoReembolso("rf_test_" + pedidosAlProveedor.size(), estadoDelRefund);
        });
        when(onvoService.obtenerReembolso(anyString()))
            .thenAnswer(inv -> new OnvoReembolso(inv.getArgument(0), estadoDelRefund));
    }

    @AfterEach
    void limpiar() {
        reembolsoRepository.deleteAll();
        pagoRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM hot_click_movimiento_stock_tb");
        pedidoRepository.deleteAll();
        productoRepository.deleteAll();
        categoriaRepository.deleteAll();
        bodegaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("un pedido, varias peticiones a la vez: un reembolso, stock y saldo revertidos una vez")
    void mismoPedido_unSoloReembolso() throws Exception {
        Pedido p = pedido("RC-1", null);
        Long pagoId = pago(p, TOTAL_PEDIDO).getId();

        List<Object> r = HilosEnParalelo.repetir(HILOS, () -> service.reembolsar(p.getId(), "admin"));

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(1);
        exigirRechazosDeNegocio(r);
        assertThat(pedidosAlProveedor).containsExactly(TOTAL_PEDIDO * CENTIMOS);
        exigirDevuelto(p, 1);
        exigirPagoDevuelto(pagoId, TOTAL_PEDIDO);
    }

    @Test
    @DisplayName("compra de varios pedidos, el mismo pedido varias veces a la vez: se devuelve solo ese y una vez")
    void mismoPedidoDeUnaCompra_unSoloReembolso() throws Exception {
        Pedido a = pedido("RC-A", "grupo-rc-1");
        Pedido b = pedido("RC-B", "grupo-rc-1");
        Long pagoId = pago(a, 2 * TOTAL_PEDIDO).getId();

        List<Object> r = HilosEnParalelo.repetir(HILOS, () -> service.reembolsar(b.getId(), "admin"));

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(1);
        exigirRechazosDeNegocio(r);
        assertThat(pedidosAlProveedor).containsExactly(TOTAL_PEDIDO * CENTIMOS);
        exigirDevuelto(b, 1);
        exigirIntacto(a);
        Pago pago = pagoRepository.findById(pagoId).orElseThrow();
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_CAPTURADO);
        assertThat(pago.getMontoReembolsado()).isEqualTo(TOTAL_PEDIDO);
        assertThat(reembolsoRepository.findAll()).singleElement()
            .satisfies(f -> assertThat(f.getEstado()).isEqualTo(PedidoReembolso.COMPLETADO));
    }

    /**
     * Si un pedido lee el cobro justo cuando otro lo está cambiando, el servicio puede rechazarlo (409) para que se
     * reintente. Lo que no puede pasar: devolver dos veces, pasar lo cobrado o que el pago no cuadre con el proveedor.
     */
    @Test
    @DisplayName("los pedidos de una compra a la vez: lo registrado cuadra con lo devuelto y el reintento completa")
    void pedidosDistintosDeUnaCompra_cuadran() throws Exception {
        List<Pedido> compra = List.of(
            pedido("RC-1A", "grupo-rc-2"), pedido("RC-1B", "grupo-rc-2"), pedido("RC-1C", "grupo-rc-2"));
        int total = compra.size() * TOTAL_PEDIDO;
        Long pagoId = pago(compra.get(0), total).getId();
        List<Callable<?>> tareas = new ArrayList<>();
        for (Pedido p : compra) tareas.add(() -> service.reembolsar(p.getId(), "admin"));

        List<Object> r = HilosEnParalelo.correr(tareas);

        exigirRechazosDeNegocio(r);
        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isPositive().isEqualTo(pedidosAlProveedor.size());
        assertThat(pagoRepository.findById(pagoId).orElseThrow().getMontoReembolsado() * CENTIMOS)
            .isEqualTo(devuelto.get());

        for (int i = 0; i < compra.size(); i++) {
            if (r.get(i) instanceof Throwable) service.reembolsar(compra.get(i).getId(), "admin");
        }
        assertThat(pedidosAlProveedor).hasSize(compra.size());
        compra.forEach(p -> exigirDevuelto(p, 1));
        exigirPagoDevuelto(pagoId, total);
    }

    @Test
    @DisplayName("la confirmación del proveedor llega repetida y a la vez: la resuelve una sola")
    void confirmacionRepetida_unSoloEfecto() throws Exception {
        Pedido p = pedido("RC-2", null);
        Long pagoId = pago(p, TOTAL_PEDIDO).getId();
        estadoDelRefund = "pending";
        service.reembolsar(p.getId(), "admin");
        estadoDelRefund = "succeeded";

        List<Object> r = HilosEnParalelo.repetir(HILOS, () -> service.resolverPorWebhook("rf_test_1"));

        assertThat(r).as("resultados %s", r).containsOnly(WebhookResultado.RESUELTO, WebhookResultado.YA_RESUELTO);
        assertThat(r.stream().filter(WebhookResultado.RESUELTO::equals)).hasSize(1);
        exigirDevuelto(p, 1);
        exigirPagoDevuelto(pagoId, TOTAL_PEDIDO);
    }

    @Test
    @DisplayName("confirmación del proveedor y registro manual a la vez: los efectos se aplican una vez")
    void confirmacionContraRegistroManual_unSoloEfecto() throws Exception {
        Pedido p = pedido("RC-3", null);
        Long pagoId = pago(p, TOTAL_PEDIDO).getId();
        estadoDelRefund = "pending";
        service.reembolsar(p.getId(), "admin");
        estadoDelRefund = "succeeded";
        List<Callable<?>> tareas = new ArrayList<>();
        for (int i = 0; i < HILOS / 2; i++) {
            tareas.add(() -> service.resolverPorWebhook("rf_test_1"));
            tareas.add(() -> service.resolverManual(p.getId(), ResolucionManual.DEVUELTO, true, "admin"));
        }

        List<Object> r = HilosEnParalelo.correr(tareas);

        exigirRechazosDeNegocio(r);
        exigirDevuelto(p, 1);
        exigirPagoDevuelto(pagoId, TOTAL_PEDIDO);
    }

    // ---------------------------------------------------------------- comprobaciones

    /** Quien pierde recibe un 409 claro; un choque de base u otra excepción es una falla. */
    private static void exigirRechazosDeNegocio(List<Object> resultados) {
        assertThat(resultados).filteredOn(Throwable.class::isInstance).as("resultados %s", resultados)
            .allSatisfy(e -> assertThat(e).isInstanceOfSatisfying(ReembolsoException.class,
                x -> assertThat(x.getStatus()).isEqualTo(409)));
    }

    private void exigirDevuelto(Pedido p, int vecesRevertido) {
        assertThat(pedidoRepository.findById(p.getId()).orElseThrow().getEstadoPedido()).isEqualTo(Constants.PEDIDO_CANCELADO);
        assertThat(stockDe(p)).as("stock repuesto una sola vez").isEqualTo(STOCK + CANTIDAD);
        verify(walletCredit, times(vecesRevertido)).registrarDevolucion(p.getId());
    }

    private void exigirIntacto(Pedido p) {
        assertThat(pedidoRepository.findById(p.getId()).orElseThrow().getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(stockDe(p)).isEqualTo(STOCK);
    }

    private void exigirPagoDevuelto(Long pagoId, int monto) {
        Pago pago = pagoRepository.findById(pagoId).orElseThrow();
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSADO);
        assertThat(pago.getMontoReembolsado()).isEqualTo(monto);
    }

    private Integer stockDe(Pedido p) {
        return productoRepository.findById(p.getItems().get(0).getProducto().getId()).orElseThrow().getStockActual();
    }

    // ---------------------------------------------------------------- datos

    private Map<String, Object> cobroActual() {
        long yaDevuelto = devuelto.get();
        String estado = "succeeded";
        if (yaDevuelto > 0) estado = yaDevuelto >= totalCobrado ? "refunded" : "partially_refunded";
        Map<String, Object> m = new HashMap<>();
        m.put("id", INTENT);
        m.put("status", estado);
        m.put("amount", totalCobrado);
        m.put("receivedAmount", totalCobrado - yaDevuelto);
        m.put("currency", "CRC");
        return m;
    }

    private Pago pago(Pedido p, int monto) {
        totalCobrado = monto * CENTIMOS;
        Pago pago = new Pago();
        pago.setMerchantToken(SESION);
        pago.setMonto(monto);
        pago.setMoneda("CRC");
        pago.setProveedor(Constants.PROVEEDOR_ONVO);
        pago.setEstadoPago(Constants.PAGO_CAPTURADO);
        pago.setPedido(p);
        pago.setUsuario(testUser);
        pago.setFechaCreacion(LocalDateTime.now(Constants.ZONA_CR));
        return pagoRepository.saveAndFlush(pago);
    }

    private Pedido pedido(String numero, String grupo) {
        Producto producto = producto(numero);
        Pedido p = new Pedido();
        p.setNumeroPedido(numero);
        p.setGrupoPago(grupo);
        p.setFechaPedido(LocalDateTime.now());
        p.setEstadoPedido(Constants.PEDIDO_PAGADO);
        p.setStockDescontadoEn(LocalDateTime.now());
        p.setUsuarioFinal(testUser);
        p.setBodega(bodega);
        p.setEmpresa(empresa);
        p.setSubtotal(TOTAL_PEDIDO);
        p.setTotalPedido(TOTAL_PEDIDO);
        p.setCostoTotalProductos(4000);
        p.setUtilidadBruta(6000);
        p.setMetodoPago("TARJETA");
        p.setMetodoEnvio(Constants.ENVIO_RETIRO);
        p.setCostoEnvio(0);
        p.setDescuentoTotal(0);
        p.setMontoImpuesto(0);
        p.setAplicaImpuesto(false);
        p.setEstado(Constants.ESTADO_ACTIVO);
        PedidoItem item = new PedidoItem();
        item.setPedido(p);
        item.setProducto(producto);
        item.setCantidad(CANTIDAD);
        item.setPrecioUnitarioMomento(TOTAL_PEDIDO / CANTIDAD);
        item.setCostoUnitarioMomento(2000);
        item.setSubtotalItem(TOTAL_PEDIDO);
        item.setUtilidadItem(6000);
        item.setDescuentoAplicado(0);
        item.setEstado(Constants.ESTADO_ACTIVO);
        p.setItems(new ArrayList<>(List.of(item)));
        return pedidoRepository.saveAndFlush(p);
    }

    private Producto producto(String numero) {
        Producto p = new Producto();
        p.setNombreProducto("Producto " + numero);
        p.setDescripcionCorta("Prueba");
        p.setSku("SKU-" + numero);
        p.setPrecioVenta(TOTAL_PEDIDO / CANTIDAD);
        p.setPrecioCompra(2000);
        p.setStockActual(STOCK);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(true);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }
}
