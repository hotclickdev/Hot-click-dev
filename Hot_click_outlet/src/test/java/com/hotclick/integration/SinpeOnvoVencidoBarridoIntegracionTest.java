package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.WebhookEventRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.sinpe.SinpeOnvoMarketplaceBarrido;
import com.hotclick.service.sinpe.SinpeOnvoMarketplaceService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * INFORME_SINPE (ensayo 1-dic-2026), bug ALTO: un SINPE marketplace con el plazo interno cumplido nunca se
 * cancelaba en HotClick. {@code vencidos()} devuelve Pagos fuera de transacción y {@code marcarFallido} leía
 * {@code pago.getPedido().getGrupoPago()} sobre un proxy sin sesión → LazyInitializationException en cada pasada,
 * pedido PENDIENTE para siempre y stock reservado.
 * Este test corre el barrido real (Spring + H2, sin transacción del test): el pedido debe quedar CANCELADO, el pago
 * FALLIDO y la reserva liberada. Solo ONVO está mockeado.
 */
@DisplayName("[SINPE ONVO] Barrido de vencidos: cancela el pedido y libera el stock")
class SinpeOnvoVencidoBarridoIntegracionTest extends BaseIntegrationTest {

    private static final String INTENT = "pi_sinpe_vencido";

    // Mismo set de @MockitoBean que OnvoSobreventaPostCobroTest: reutiliza ese contexto de Spring (ver nota allí).
    @MockitoBean private OnvoService onvoService;

    @Autowired private SinpeOnvoMarketplaceBarrido barrido;
    @Autowired private com.hotclick.service.payment.PagoEstadoConsultaService estado;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private PagoRepository pagoRepository;
    @Autowired private WebhookEventRepository webhookEventRepository;

    private Empresa empresa;
    private Bodega bodega;
    private Categoria categoria;

    @BeforeEach
    void armar() {
        reset(notificacionEmailService);
        when(onvoService.isPagosDisponibles()).thenReturn(true);
        when(onvoService.isMockMode()).thenReturn(false);
        when(onvoService.modoEsperado()).thenReturn("live");

        String slug = "sinpe-venc-" + System.nanoTime();
        empresa = new Empresa();
        empresa.setNombreEmpresa("SinpeVencido");
        empresa.setSlug(slug);
        empresa.setCorreoEmpresa(slug + "@test.cr");
        empresa.setEstadoEmpresa("ACTIVO");
        empresa.setFechaRegistro(LocalDateTime.now(Constants.ZONA_CR));
        empresa = empresaRepository.saveAndFlush(empresa);

        bodega = new Bodega();
        bodega.setNombreBodega("Bodega SINPE vencido");
        bodega.setDireccionExacta("Calle Test");
        bodega.setTelefono("00000000");
        bodega.setProvincia("San José");
        bodega.setCanton("Escazú");
        bodega.setHorarioApertura(java.time.LocalTime.of(8, 0));
        bodega.setHorarioCierre(java.time.LocalTime.of(18, 0));
        bodega.setAdminCliente(adminUser);
        bodega.setEmpresa(empresa);
        bodega.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegaRepository.saveAndFlush(bodega);

        categoria = new Categoria();
        categoria.setNombreCategoria("Cat-SinpeVenc-" + System.nanoTime());
        categoria.setEstado(Constants.ESTADO_ACTIVO);
        categoria.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(categoria);
    }

    /**
     * Una pasada del barrido real, sin el proxy de ShedLock: lockAtLeastFor=PT10S saltaría la segunda pasada
     * (y la del siguiente test) dentro de la misma ventana.
     */
    private void pasada() {
        SinpeOnvoMarketplaceBarrido sinLock = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(barrido);
        sinLock.barrer();
    }

    @AfterEach
    void limpiar() {
        webhookEventRepository.deleteAll();
        pagoRepository.deleteAll();
        pedidoRepository.deleteAll();
        productoRepository.deleteAll();
        categoriaRepository.deleteAll();
        bodegaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    /** Producto con 10 en stock y 1 unidad reservada por el pedido SINPE. */
    private Producto producto() {
        Producto p = new Producto();
        p.setNombreProducto("Producto SINPE vencido");
        p.setSku("SKU-SINPE-VENC-" + System.nanoTime());
        p.setPrecioVenta(1000);
        p.setPrecioCompra(700);
        p.setStockActual(10);
        p.setStockReservado(1);
        p.setStockMinimo(0);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setEsPersonalizado(false);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }

    /** Pedido PENDIENTE de 1 unidad (reservada) con su Pago SINPE ONVO PENDIENTE y el plazo interno ya cumplido. */
    private Pedido pedidoSinpeVencido(Producto producto, String grupoPago) {
        Pedido p = new Pedido();
        p.setNumeroPedido("SV-" + (System.nanoTime() % 1_000_000));
        p.setStockReservadoEn(LocalDateTime.now(Constants.ZONA_CR).minusMinutes(40));
        p.setFechaPedido(LocalDateTime.now(Constants.ZONA_CR).minusMinutes(40));
        p.setEstadoPedido(Constants.PEDIDO_PENDIENTE);
        p.setUsuarioFinal(testUser);
        p.setBodega(bodega);
        p.setEmpresa(empresa);
        p.setGrupoPago(grupoPago);
        p.setSubtotal(1000);
        p.setTotalPedido(1000);
        p.setCostoTotalProductos(700);
        p.setUtilidadBruta(300);
        p.setMetodoPago(Constants.PROVEEDOR_SINPE);
        p.setMetodoEnvio(Constants.ENVIO_RETIRO);
        p.setCostoEnvio(0);
        p.setDescuentoTotal(0);
        p.setMontoImpuesto(0);
        p.setAplicaImpuesto(false);
        p.setEstado(Constants.ESTADO_ACTIVO);
        PedidoItem item = new PedidoItem();
        item.setCantidad(1);
        item.setPrecioUnitarioMomento(1000);
        item.setCostoUnitarioMomento(700);
        item.setSubtotalItem(1000);
        item.setUtilidadItem(300);
        item.setProducto(producto);
        item.setPedido(p);
        p.setItems(new ArrayList<>(List.of(item)));
        p = pedidoRepository.saveAndFlush(p);

        Pago pago = new Pago();
        pago.setMerchantToken(SinpeOnvoMarketplaceService.PREFIJO + INTENT);
        pago.setMonto(1000);
        pago.setMoneda("CRC");
        pago.setProveedor(Constants.PROVEEDOR_SINPE);
        pago.setEstadoPago(Constants.PAGO_PENDIENTE);
        pago.setPedido(p);
        pago.setUsuario(testUser);
        pago.setFechaCreacion(LocalDateTime.now(Constants.ZONA_CR).minusMinutes(40));
        pago.setPlazoInternoSinpe(LocalDateTime.now(Constants.ZONA_CR).minusMinutes(5));
        pagoRepository.saveAndFlush(pago);
        return p;
    }

    @Test
    @DisplayName("Plazo cumplido y ONVO confirma canceled: pedido CANCELADO, pago FALLIDO, reserva liberada; la 2.ª pasada no repite")
    void vencidoSeCancelaYLiberaStock() {
        Producto producto = producto();
        Pedido pedido = pedidoSinpeVencido(producto, "grp-sinpe-venc-" + System.nanoTime());
        // ONVO: primero el intent sigue abierto (el comprador no pagó); tras el POST cancel, el GET dice canceled.
        doReturn(Map.of("id", INTENT, "status", "requires_payment_method"))
            .doReturn(Map.of("id", INTENT, "status", "canceled"))
            .when(onvoService).obtenerPaymentIntent(INTENT);

        pasada();

        verify(onvoService, times(1)).cancelarPaymentIntent(INTENT);
        assertThat(pedidoRepository.findById(pedido.getId()).orElseThrow().getEstadoPedido())
            .isEqualTo(Constants.PEDIDO_CANCELADO);
        Pago pago = pagoRepository.findByMerchantToken(SinpeOnvoMarketplaceService.PREFIJO + INTENT).orElseThrow();
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_FALLIDO);
        Producto tras = productoRepository.findById(producto.getId()).orElseThrow();
        assertThat(tras.getStockReservado()).as("la reserva del pedido vencido se libera").isZero();
        assertThat(tras.getStockActual()).as("no se vendió nada").isEqualTo(10);

        // Segunda pasada: el pago ya no está PENDIENTE, no vuelve a liberar ni a llamar a ONVO.
        pasada();
        verify(onvoService, times(1)).cancelarPaymentIntent(INTENT);
        assertThat(productoRepository.findById(producto.getId()).orElseThrow().getStockReservado()).isZero();
    }

    @Test
    @DisplayName("Pedido sin grupo (legado): también se cancela y libera")
    void vencidoSinGrupoTambienSeCancela() {
        Producto producto = producto();
        Pedido pedido = pedidoSinpeVencido(producto, null);
        doReturn(Map.of("id", INTENT, "status", "canceled")).when(onvoService).obtenerPaymentIntent(INTENT);

        pasada();

        assertThat(pedidoRepository.findById(pedido.getId()).orElseThrow().getEstadoPedido())
            .isEqualTo(Constants.PEDIDO_CANCELADO);
        assertThat(productoRepository.findById(producto.getId()).orElseThrow().getStockReservado()).isZero();
    }

    @Test
    @DisplayName("ONVO rechaza el SINPE antes del plazo: el estado avisa sinpeRechazado=true sin cancelar el pedido")
    void rechazoSeAvisaSinEsperarElPlazo() {
        Producto producto = producto();
        Pedido pedido = pedidoSinpeVencido(producto, null);
        Pago pago = pagoRepository.findByMerchantToken(SinpeOnvoMarketplaceService.PREFIJO + INTENT).orElseThrow();
        pago.setPlazoInternoSinpe(LocalDateTime.now(Constants.ZONA_CR).plusMinutes(20)); // todavía en plazo
        pagoRepository.saveAndFlush(pago);
        doReturn(Map.of("id", INTENT, "status", "requires_payment_method", "mode", "live",
                "lastPaymentError", Map.of("code", "transaction_declined")))
            .when(onvoService).obtenerPaymentIntent(INTENT);

        var r = estado.consultar(pedido.getNumeroPedido(), testUser.getCorreo(), null);

        assertThat(r.getEstadoPago()).isEqualTo(Constants.PAGO_PENDIENTE);
        assertThat(r.getSinpeRechazado()).isTrue();
        assertThat(pedidoRepository.findById(pedido.getId()).orElseThrow().getEstadoPedido())
            .as("solo informa: el pedido lo cierra el barrido").isEqualTo(Constants.PEDIDO_PENDIENTE);
    }

    @Test
    @DisplayName("Intent abierto sin error: sinpeRechazado=false")
    void intentAbiertoNoEsRechazo() {
        Producto producto = producto();
        Pedido pedido = pedidoSinpeVencido(producto, null);
        doReturn(Map.of("id", INTENT, "status", "requires_payment_method", "mode", "live"))
            .when(onvoService).obtenerPaymentIntent(INTENT);

        var r = estado.consultar(pedido.getNumeroPedido(), testUser.getCorreo(), null);

        assertThat(r.getSinpeRechazado()).isFalse();
    }
}
