package com.hotclick.integration;

import com.hotclick.controller.storefront.StorefrontGuestOrderService;
import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.dto.StorefrontPedidoDTO;
import com.hotclick.dto.VentaRequestDTO;
import com.hotclick.exception.StockInsuficienteException;
import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.VentaService;
import com.hotclick.service.payment.StockReservationService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

/**
 * Sobreventa y orden de bloqueos (CONC-08) con los servicios reales de venta y de reserva del checkout.
 * {@code StockRaceConditionTest} cubre la operación suelta de {@code StockService}; aquí va el flujo completo.
 * H2 sirve para el invariante; el comportamiento exacto de los bloqueos de PostgreSQL necesita una prueba con esa base.
 */
@DisplayName("[STOCK] Venta y reserva del checkout con varios hilos")
class StockVentaYReservaConcurrenteTest extends BaseIntegrationTest {

    @MockitoSpyBean private ProductoRepository productoRepository;
    @Autowired private VentaService ventaService;
    @Autowired private StockReservationService reservas;
    @Autowired private StorefrontGuestOrderService pedidosInvitado;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private PlatformTransactionManager transacciones;

    private Empresa empresa;
    private Categoria categoria;
    private Bodega bodega;

    @BeforeEach
    void datos() {
        Empresa e = new Empresa();
        e.setNombreEmpresa("stock-paralelo");
        e.setSlug("stock-paralelo");
        e.setCorreoEmpresa("stock-paralelo@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setVisibilidadPublica(true);
        e.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(e);

        Categoria c = new Categoria();
        c.setNombreCategoria("Cat-Stock-Paralelo");
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(c);

        Bodega b = new Bodega();
        b.setNombreBodega("Bodega Stock Paralelo");
        b.setDireccionExacta("Calle 1");
        b.setTelefono("00000006");
        b.setHorarioApertura(LocalTime.of(8, 0));
        b.setHorarioCierre(LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegaRepository.saveAndFlush(b);
    }

    @AfterEach
    void limpiar() {
        jdbcTemplate.update("DELETE FROM hot_click_movimiento_stock_tb");
        pedidoRepository.deleteAll();
        productoRepository.deleteAll();
        bodegaRepository.deleteAll();
        categoriaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    private Long producto(String nombre, int stock) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku("PAR-" + nombre);
        p.setPrecioVenta(1500);
        p.setPrecioCompra(500);
        p.setStockActual(stock);
        p.setStockReservado(0);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(true);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p).getId();
    }

    private Producto leer(Long id) {
        return productoRepository.findById(id).orElseThrow();
    }

    private Callable<?> venta(Long... productos) {
        VentaRequestDTO dto = new VentaRequestDTO();
        dto.setBodegaId(bodega.getId());
        dto.setMetodoPago("EFECTIVO");
        List<VentaRequestDTO.ItemVentaDTO> items = new ArrayList<>();
        for (Long id : productos) {
            VentaRequestDTO.ItemVentaDTO i = new VentaRequestDTO.ItemVentaDTO();
            i.setProductoId(id);
            i.setCantidad(1);
            items.add(i);
        }
        dto.setItems(items);
        return () -> ventaService.crearVenta(dto, adminUser.getCorreo(), empresa.getId()).getId();
    }

    private Callable<?> reserva(Long... productos) {
        List<PaymentCheckoutRequest.ItemDTO> items = new ArrayList<>();
        for (Long id : productos) {
            PaymentCheckoutRequest.ItemDTO i = new PaymentCheckoutRequest.ItemDTO();
            i.setProductoId(id);
            i.setCantidad(1);
            items.add(i);
        }
        return () -> {
            new TransactionTemplate(transacciones).executeWithoutResult(s -> reservas.reserveForCheckout(items));
            return "OK";
        };
    }

    @Test
    @DisplayName("8 ventas a la vez con 3 unidades: se venden 3, el resto recibe «sin stock» y nunca queda negativo")
    void ventas_noSobrevenden() throws Exception {
        Long id = producto("Taza", 3);

        List<Object> r = HilosEnParalelo.repetir(8, venta(id));

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(3);
        assertThat(HilosEnParalelo.de(r, StockInsuficienteException.class)).as("resultados %s", r).isEqualTo(5);
        assertThat(leer(id).getStockActual()).isZero();
        assertThat(pedidoRepository.count()).isEqualTo(3);
    }

    @Test
    @DisplayName("checkout: 8 carritos con los mismos 2 productos en orden cruzado reservan 4 y ninguno choca")
    void reservas_ordenCruzado_sinChoqueNiSobreventa() throws Exception {
        Long a = producto("A", 4);
        Long b = producto("B", 4);
        List<Callable<?>> carritos = new ArrayList<>();
        for (int i = 0; i < 8; i++) carritos.add(i % 2 == 0 ? reserva(a, b) : reserva(b, a));

        List<Object> r = HilosEnParalelo.correr(carritos);

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(4);
        assertThat(HilosEnParalelo.de(r, StockInsuficienteException.class)).as("resultados %s", r).isEqualTo(4);
        assertThat(List.of(leer(a).getStockReservado(), leer(b).getStockReservado())).containsExactly(4, 4);
    }

    @Test
    @DisplayName("última unidad: una venta y un checkout a la vez, solo uno se la lleva")
    void ventaContraReserva_ultimaUnidad() throws Exception {
        Long id = producto("Unica", 1);

        List<Object> r = HilosEnParalelo.correr(List.<Callable<?>>of(venta(id), reserva(id)));

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(1);
        // El que pierde ve «sin stock» o, si la venta ganó antes, el producto ya marcado como no disponible.
        assertThat(r.stream().filter(x -> x instanceof StockInsuficienteException
                || (x instanceof IllegalStateException e && e.getMessage().startsWith("Producto no disponible"))).count())
            .as("resultados %s", r).isEqualTo(1);
        assertThat(leer(id).getStockDisponible()).isZero();
    }

    @Test
    @DisplayName("protege: dos ventas a la vez con los productos en el mismo orden terminan bien")
    void ventas_mismoOrden_terminanLasDos() throws Exception {
        Long a = producto("A", 5);
        Long b = producto("B", 5);

        List<Object> r = HilosEnParalelo.correr(List.<Callable<?>>of(venta(a, b), venta(a, b)));

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(2);
        assertThat(List.of(leer(a).getStockActual(), leer(b).getStockActual())).containsExactly(3, 3);
    }

    /** Cada hilo se detiene tras su primer candado por línea, para que los dos tengan algo tomado a la vez. */
    private void juntarTrasElPrimerBloqueo() {
        HilosEnParalelo.Cita cita = new HilosEnParalelo.Cita(2);
        Set<Thread> conPrimerBloqueo = ConcurrentHashMap.newKeySet();
        doAnswer(inv -> {
            Object bloqueado = HilosEnParalelo.real(inv);
            if (conPrimerBloqueo.add(Thread.currentThread())) cita.esperar();
            return bloqueado;
        }).when(productoRepository).findByIdForUpdate(anyLong());
    }

    private Callable<?> pedidoInvitado(String correo, Long... productos) {
        StorefrontPedidoDTO dto = new StorefrontPedidoDTO();
        dto.setNombreCliente("Persona");
        dto.setCorreoCliente(correo);
        dto.setTelefonoCliente("00000000");
        dto.setMetodoPago("SINPE_MOVIL");
        dto.setMetodoEnvio("RETIRO");
        List<StorefrontPedidoDTO.ItemDTO> items = new ArrayList<>();
        for (Long id : productos) items.add(new StorefrontPedidoDTO.ItemDTO(id, 1));
        dto.setItems(items);
        return () -> pedidosInvitado.crearPedido(empresa, dto).getId();
    }

    @Test
    @DisplayName("dos pedidos de invitado con los mismos productos en orden cruzado: los dos terminan bien")
    void pedidosInvitado_ordenCruzado_sinInterbloqueo() throws Exception {
        bodega.setPermiteRetiroCliente(true);
        bodega = bodegaRepository.saveAndFlush(bodega);
        Long a = producto("A", 5);
        Long b = producto("B", 5);
        juntarTrasElPrimerBloqueo();

        List<Object> r = HilosEnParalelo.correr(List.<Callable<?>>of(
            pedidoInvitado("uno@test.cr", a, b), pedidoInvitado("dos@test.cr", b, a)));

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(2);
        assertThat(List.of(leer(a).getStockReservado(), leer(b).getStockReservado())).containsExactly(2, 2);
    }

    @Test
    @DisplayName("dos ventas con los mismos productos en orden cruzado: las dos terminan bien")
    void ventas_ordenCruzado_sinInterbloqueo() throws Exception {
        Long a = producto("A", 5);
        Long b = producto("B", 5);
        juntarTrasElPrimerBloqueo();

        List<Object> r = HilosEnParalelo.correr(List.<Callable<?>>of(venta(a, b), venta(b, a)));

        assertThat(HilosEnParalelo.exitos(r)).as("resultados %s", r).isEqualTo(2);
        assertThat(List.of(leer(a).getStockActual(), leer(b).getStockActual())).containsExactly(3, 3);
    }
}
