package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.MovimientoStock;
import com.hotclick.model.Pedido;
import com.hotclick.model.Producto;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MovimientoStockRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.PedidoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Regla del dueño: una vez notificada la entrega no se cancela ni se devuelve. La guía y la cancelación compiten por
 * el mismo pedido y solo una puede ganar; el stock vuelve únicamente si ganó la cancelación.
 */
@DisplayName("Cancelar y asignar guía al mismo tiempo: gana una sola y el stock cuadra")
class CancelarContraGuiaConcurrenteTest extends BaseIntegrationTest {

    @Autowired private PedidoService pedidoService;
    @Autowired private EmpresaRepository empresas;
    @Autowired private BodegaRepository bodegas;
    @Autowired private CategoriaRepository categorias;
    @Autowired private ProductoRepository productos;
    @Autowired private PedidoRepository pedidos;
    @Autowired private MovimientoStockRepository movimientos;
    @Autowired private PlatformTransactionManager txManager;

    private Long pedidoId;
    private Long productoId;

    @BeforeEach
    void armar() {
        LocalDateTime ahora = LocalDateTime.now(Constants.ZONA_CR);
        String slug = "guia-" + System.nanoTime();
        Empresa empresa = new Empresa();
        empresa.setNombreEmpresa("Guia");
        empresa.setSlug(slug);
        empresa.setCorreoEmpresa(slug + "@test.cr");
        empresa.setEstadoEmpresa("ACTIVO");
        empresa.setFechaRegistro(ahora);
        empresa = empresas.saveAndFlush(empresa);
        Bodega bodega = new Bodega();
        bodega.setNombreBodega("Bodega guia");
        bodega.setDireccionExacta("Calle Test");
        bodega.setTelefono("00000000");
        bodega.setAdminCliente(adminUser);
        bodega.setEmpresa(empresa);
        bodega.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegas.saveAndFlush(bodega);
        Categoria categoria = new Categoria();
        categoria.setNombreCategoria("Cat-" + slug);
        categoria.setEstado(Constants.ESTADO_ACTIVO);
        categoria.setAdminCliente(adminUser);
        categoria = categorias.saveAndFlush(categoria);
        Producto producto = new Producto();
        producto.setNombreProducto("Taza");
        producto.setDescripcionCorta("x");
        producto.setSku("SKU-" + slug);
        producto.setPrecioVenta(5000);
        producto.setPrecioCompra(2000);
        producto.setStockActual(3);
        producto.setStockMinimo(1);
        producto.setEstado(Constants.ESTADO_ACTIVO);
        producto.setVisibleCatalogo(true);
        producto.setCategoria(categoria);
        producto.setEmpresa(empresa);
        producto.setBodega(bodega);
        producto.setAdminCliente(adminUser);
        producto.setFechaCreacion(ahora);
        producto = productos.saveAndFlush(producto);
        productoId = producto.getId();
        pedidoId = pedidos.saveAndFlush(pedidoPagado(empresa, bodega, ahora)).getId();
        // La venta descontó 2 unidades (quedan 3).
        MovimientoStock venta = new MovimientoStock();
        venta.setProducto(producto);
        venta.setTipoMovimiento(MovimientoStock.VENTA);
        venta.setCantidad(2);
        venta.setStockActualAntes(5);
        venta.setStockActualDespues(3);
        venta.setStockReservadoAntes(0);
        venta.setStockReservadoDespues(0);
        venta.setFechaMovimiento(ahora);
        venta.setReferenciaTipo("PEDIDO");
        venta.setReferenciaId(pedidoId);
        movimientos.saveAndFlush(venta);
    }

    /** Pagado por la vía histórica sin Pago: así la cancelación no depende de la pasarela y solo compite con la guía. */
    private Pedido pedidoPagado(Empresa empresa, Bodega bodega, LocalDateTime ahora) {
        Pedido p = new Pedido();
        p.setNumeroPedido("ORD-GUIA-" + System.nanoTime() % 1_000_000);
        p.setFechaPedido(ahora);
        p.setEstadoPedido(Constants.PEDIDO_PAGADO);
        p.setOrigen("WEB");
        p.setUsuarioFinal(testUser);
        p.setBodega(bodega);
        p.setEmpresa(empresa);
        p.setSubtotal(10000);
        p.setTotalPedido(10000);
        p.setCostoTotalProductos(4000);
        p.setUtilidadBruta(6000);
        p.setMetodoPago("GIFT_CARD");
        p.setGiftCardCodigo("GC-TEST");
        p.setGiftCardMonto(10000);
        p.setMetodoEnvio(Constants.ENVIO_DOMICILIO);
        p.setCostoEnvio(0);
        p.setDescuentoTotal(0);
        p.setMontoImpuesto(0);
        p.setAplicaImpuesto(false);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setStockDescontadoEn(ahora);
        p.setItems(new ArrayList<>());
        return p;
    }

    @AfterEach
    void limpiar() {
        movimientos.deleteAll();
        pedidos.deleteAll();
        productos.deleteAll();
        categorias.deleteAll();
        bodegas.deleteAll();
        empresas.deleteAll();
    }

    @RepeatedTest(5)
    @DisplayName("Simultáneas: una gana y la otra se rechaza")
    void ganaUnaSola() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch salida = new CountDownLatch(1);
            Future<Boolean> cancelacion = pool.submit(intento(salida,
                () -> pedidoService.cambiarEstado(pedidoId, Constants.PEDIDO_CANCELADO, null)));
            Future<Boolean> guia = pool.submit(intento(salida, () -> pedidoService.asignarGuia(pedidoId, "RR123456789CR")));
            salida.countDown();
            boolean cancelo = cancelacion.get(30, TimeUnit.SECONDS);
            boolean despacho = guia.get(30, TimeUnit.SECONDS);

            assertThat(cancelo).isNotEqualTo(despacho);
            assertThat(estado()).isEqualTo(cancelo ? Constants.PEDIDO_CANCELADO : Constants.PEDIDO_ENVIADO);
            assertThat(stock()).isEqualTo(cancelo ? 5 : 3);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("Si la guía se confirma después de que la cancelación leyó el pedido, la cancelación se rechaza")
    void copiaViejaNoCancela() {
        TransactionTemplate afuera = new TransactionTemplate(txManager);
        TransactionTemplate aparte = new TransactionTemplate(txManager);
        aparte.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);

        assertThatThrownBy(() -> afuera.executeWithoutResult(tx -> {
            assertThat(pedidos.findById(pedidoId).orElseThrow().getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
            aparte.executeWithoutResult(otra -> pedidoService.asignarGuia(pedidoId, "RR123456789CR"));
            pedidoService.cambiarEstado(pedidoId, Constants.PEDIDO_CANCELADO, null);
        })).isInstanceOf(IllegalArgumentException.class);

        assertThat(estado()).isEqualTo(Constants.PEDIDO_ENVIADO);
        assertThat(stock()).isEqualTo(3);
    }

    @Test
    @DisplayName("Cancelar primero devuelve lo que registró la venta y después no se puede despachar")
    void cancelarPrimero() {
        pedidoService.cambiarEstado(pedidoId, Constants.PEDIDO_CANCELADO, null);
        assertThat(stock()).isEqualTo(5);
        assertThatThrownBy(() -> pedidoService.asignarGuia(pedidoId, "RR123456789CR"))
            .isInstanceOf(com.hotclick.exception.PedidoNoDespachableException.class);
        assertThat(movimientos.sumarPorProducto(MovimientoStock.DEVOLUCION, "PEDIDO", pedidoId))
            .singleElement().satisfies(m -> assertThat(m.getCantidad()).isEqualTo(2L));
    }

    private static Callable<Boolean> intento(CountDownLatch salida, Callable<Pedido> accion) {
        return () -> {
            salida.await();
            try {
                accion.call();
                return true;
            } catch (RuntimeException rechazada) {
                return false;
            }
        };
    }

    private String estado() {
        return pedidos.findById(pedidoId).orElseThrow().getEstadoPedido();
    }

    private int stock() {
        return productos.findById(productoId).orElseThrow().getStockActual();
    }
}
