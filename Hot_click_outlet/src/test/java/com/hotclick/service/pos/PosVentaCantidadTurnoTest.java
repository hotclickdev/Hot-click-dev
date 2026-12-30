package com.hotclick.service.pos;

import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.dto.PosVentaDTO;
import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.Producto;
import com.hotclick.model.TurnoCaja;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.SelfCheckoutService;
import com.hotclick.service.StockService;
import com.hotclick.service.TelegramNotificacionClienteService;
import com.hotclick.service.TurnoCajaService;
import com.hotclick.service.VentaAvisoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.cache.CacheManager;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PosVentaService — cantidad > 0 y turno abierto (C-01, C-05)")
class PosVentaCantidadTurnoTest {

    @Mock private UsuarioRepository usuarioRepository;
    @Mock ClienteMostradorResolver clienteMostradorResolver;
    @Mock com.hotclick.repository.PosVentaTurnoRepository ventaTurnoRepository;

    @org.junit.jupiter.api.BeforeEach
    void mostradorDelegaAlRepo() {
        org.mockito.Mockito.lenient().when(clienteMostradorResolver.mostrador())
            .thenAnswer(i -> usuarioRepository.findById(Constants.ID_USUARIO_MOSTRADOR).orElseThrow());
    }
    @Mock private EmpresaRepository empresaRepository;
    @Mock private BodegaRepository bodegaRepository;
    @Mock private ProductoRepository productoRepository;
    @Mock private PedidoRepository pedidoRepository;
    @Mock private StockService stockService;
    @Mock private TurnoCajaService turnoCajaService;
    @Mock private CacheManager cacheManager;
    @Mock private TelegramNotificacionClienteService telegramNotificacionClienteService;
    @Mock private VentaAvisoService ventaAvisoService;
    @Mock private CompanyScope companyScope;

    @InjectMocks private PosVentaService service;

    private Empresa empresa;
    private Bodega bodega;
    private Producto producto;
    private Usuario cliente;
    private TurnoCaja turno;

    @BeforeEach
    void setUp() {
        empresa = new Empresa();
        empresa.setId(1L);
        bodega = new Bodega();
        bodega.setId(2L);
        bodega.setEmpresa(empresa);
        producto = new Producto();
        producto.setId(10L);
        producto.setNombreProducto("Cable");
        producto.setPrecioVenta(5000);
        producto.setPrecioCompra(2000);
        producto.setStockActual(10);
        producto.setStockReservado(0);
        producto.setEmpresa(empresa);
        cliente = new Usuario();
        cliente.setId(Constants.ID_USUARIO_MOSTRADOR);
        cliente.setNombre("Mostrador");

        when(empresaRepository.findById(1L)).thenReturn(Optional.of(empresa));
        when(usuarioRepository.findById(Constants.ID_USUARIO_MOSTRADOR)).thenReturn(Optional.of(cliente));
        when(bodegaRepository.findByEmpresaIdAndEstado(1L, Constants.ESTADO_ACTIVO))
            .thenReturn(List.of(bodega));
        when(productoRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(producto));
        // BAJO-1 (#428): el dueño se lee sin lock (consulta escalar) antes del FOR UPDATE.
        org.mockito.Mockito.lenient().when(productoRepository.findEmpresaIdById(any())).thenAnswer(i ->
            productoRepository.findByIdForUpdate(i.getArgument(0)).map(Producto::getEmpresaId));
        when(pedidoRepository.save(any(Pedido.class))).thenAnswer(inv -> {
            Pedido p = inv.getArgument(0);
            p.setId(99L);
            return p;
        });
        turno = new TurnoCaja();
        turno.setId(77L);
        turno.setEmpresa(empresa);
        when(turnoCajaService.getTurnoActivo(5L, 1L)).thenReturn(Optional.of(turno));
        when(turnoCajaService.bloquearTurno(77L)).thenReturn(turno);
        when(cacheManager.getCache(anyString())).thenReturn(null);
    }

    private PosVentaDTO venta(Integer cantidad) {
        PosVentaDTO dto = new PosVentaDTO();
        dto.setMetodoPago("EFECTIVO");
        PosVentaDTO.Item item = new PosVentaDTO.Item();
        item.setProductoId(10L);
        item.setCantidad(cantidad);
        dto.setItems(List.of(item));
        return dto;
    }

    private void sinEfectos() {
        verify(stockService, never()).descontarPorVentaPOS(any(), anyInt(), anyString(), anyString());
        verify(pedidoRepository, never()).save(any());
        verify(turnoCajaService, never()).actualizarTotales(any(), any(), any());
        assertThat(producto.getStockActual()).isEqualTo(10);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, -1, -5})
    @DisplayName("C-01: cantidad <= 0 → IllegalArgumentException (400), sin tocar stock, pedido ni turno")
    void cantidadNoPositiva_rechaza(int cantidad) {
        assertThatThrownBy(() -> service.crearVenta(venta(cantidad), 5L, 1L, "caja@test.cr"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("cantidad");
        sinEfectos();
    }

    @Test
    @DisplayName("C-01: cantidad mayor a 999 → rechazada")
    void cantidadExcesiva_rechaza() {
        assertThatThrownBy(() -> service.crearVenta(venta(1000), 5L, 1L, "caja@test.cr"))
            .isInstanceOf(IllegalArgumentException.class);
        sinEfectos();
    }

    @Test
    @DisplayName("C-05: sin turno abierto → IllegalStateException (400) 'Abrí caja', sin efectos")
    void sinTurnoAbierto_rechaza() {
        when(turnoCajaService.getTurnoActivo(5L, 1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.crearVenta(venta(1), 5L, 1L, "caja@test.cr"))
            .isInstanceOf(com.hotclick.exception.TurnoCajaRequeridoException.class)
            .hasMessageContaining("Abrí caja");
        sinEfectos();
    }

    @Test
    @DisplayName("C-05: turno abierto de otro negocio → rechazado")
    void turnoDeOtraEmpresa_rechaza() {
        Empresa otra = new Empresa();
        otra.setId(2L);
        turno.setEmpresa(otra);
        assertThatThrownBy(() -> service.crearVenta(venta(1), 5L, 1L, "caja@test.cr"))
            .isInstanceOf(com.hotclick.exception.TurnoCajaRequeridoException.class);
        sinEfectos();
    }

    @Test
    @DisplayName("C-05: turno cerrado tras la lectura → IllegalStateException 'ya está cerrado', sin pedido")
    void turnoCerrado_rechaza() {
        TurnoCaja cerrado = new TurnoCaja();
        cerrado.setId(77L);
        cerrado.setEmpresa(empresa);
        cerrado.setEstado("CERRADO");
        when(turnoCajaService.bloquearTurno(77L)).thenReturn(cerrado);
        assertThatThrownBy(() -> service.crearVenta(venta(1), 5L, 1L, "caja@test.cr"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("cerrado");
        sinEfectos();
    }

    @Test
    @DisplayName("C-05: si falla sumar al turno, la venta falla (no se traga el error)")
    void falloAlActualizarTurno_propaga() {
        org.mockito.Mockito.doThrow(new IllegalStateException("x"))
            .when(turnoCajaService).actualizarTotales(any(), any(), any());
        assertThatThrownBy(() -> service.crearVenta(venta(1), 5L, 1L, "caja@test.cr"))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("feliz: turno abierto y cantidad 2 → suma al turno")
    void ventaValida_sumaAlTurno() {
        Pedido p = service.crearVenta(venta(2), 5L, 1L, "caja@test.cr");
        assertThat(p.getTotalPedido()).isEqualTo(10000);
        verify(turnoCajaService).actualizarTotales(77L, "EFECTIVO", 10000);
    }

    private PosVentaDTO ventaConLineas(int n) {
        PosVentaDTO dto = new PosVentaDTO();
        dto.setMetodoPago("EFECTIVO");
        List<PosVentaDTO.Item> items = new java.util.ArrayList<>();
        for (int k = 0; k < n; k++) {
            PosVentaDTO.Item item = new PosVentaDTO.Item();
            item.setProductoId(10L);
            item.setCantidad(1);
            items.add(item);
        }
        dto.setItems(items);
        return dto;
    }

    @Test
    @DisplayName("Tope: el POS usa la constante compartida de PR 553 (PaymentCheckoutRequest.MAX_ITEMS)")
    void topeEsConstanteCompartida() {
        assertThat(PosVentaService.MAX_LINEAS_POS).isEqualTo(PaymentCheckoutRequest.MAX_ITEMS);
        assertThat(PosVentaService.MAX_LINEAS_POS).isEqualTo(SelfCheckoutService.MAX_LINEAS_POR_PEDIDO);
    }

    @Test
    @DisplayName("Tope: 51 líneas en crearVenta → IllegalArgumentException (400), sin efectos")
    void crearVenta_masDe50Lineas_rechaza() {
        assertThatThrownBy(() -> service.crearVenta(ventaConLineas(PaymentCheckoutRequest.MAX_ITEMS + 1), 5L, 1L, "caja@test.cr"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("El pedido no puede tener más de " + PaymentCheckoutRequest.MAX_ITEMS + " productos distintos");
        sinEfectos();
        sinLecturasDeBase();
    }

    /** El tope corre antes de consultar la base: ningún repositorio ni servicio de stock/turno se toca. */
    private void sinLecturasDeBase() {
        org.mockito.Mockito.verifyNoInteractions(empresaRepository, bodegaRepository, productoRepository,
            pedidoRepository, stockService, turnoCajaService, usuarioRepository, ventaTurnoRepository);
    }

    @Test
    @DisplayName("Tope: 51 líneas en cotizarCobro → IllegalArgumentException")
    void cotizar_masDe50Lineas_rechaza() {
        assertThatThrownBy(() -> service.cotizarCobro(ventaConLineas(PaymentCheckoutRequest.MAX_ITEMS + 1), 1L))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(PosVentaService.MENSAJE_MAX_LINEAS_POS);
        sinLecturasDeBase();
    }

    @Test
    @DisplayName("Tope: exactamente 50 líneas no se rechaza por el tope")
    void crearVenta_50Lineas_noRechazaPorTope() {
        try {
            service.crearVenta(ventaConLineas(PaymentCheckoutRequest.MAX_ITEMS), 5L, 1L, "caja@test.cr");
        } catch (RuntimeException e) {
            assertThat(e.getMessage() == null ? "" : e.getMessage()).doesNotContain("productos distintos");
        }
    }
}
