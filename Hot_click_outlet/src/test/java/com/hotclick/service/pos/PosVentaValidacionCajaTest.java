package com.hotclick.service.pos;

import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.dto.PosVentaDTO;
import com.hotclick.exception.PosValidacionException;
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
@DisplayName("PosVentaService — validación de caja: monto recibido, descuento y cliente (F2-04/05/07)")
class PosVentaValidacionCajaTest {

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
    @Mock private com.hotclick.controller.crm.CrmAccessGuard crmAccessGuard;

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
        when(companyScope.hasAuthority("pos.descuento")).thenReturn(true);
    }

    private PosVentaDTO venta(int cantidad, Integer recibido, Integer descuento, Long clienteId) {
        PosVentaDTO dto = new PosVentaDTO();
        dto.setMetodoPago("EFECTIVO");
        dto.setMontoRecibido(recibido);
        dto.setDescuentoGlobal(descuento);
        dto.setClienteId(clienteId);
        PosVentaDTO.Item item = new PosVentaDTO.Item();
        item.setProductoId(10L);
        item.setCantidad(cantidad);
        dto.setItems(List.of(item));
        return dto;
    }

    private void sinEfectos() {
        verify(pedidoRepository, never()).save(any());
        verify(turnoCajaService, never()).actualizarTotales(any(), any(), any());
    }

    // ---- F2-04: monto recibido ----

    @Test
    @DisplayName("F2-04: efectivo con monto recibido menor al total → 400 y la venta no se registra")
    void recibidoMenorAlTotal() {
        // total = 5000
        assertThatThrownBy(() -> service.crearVenta(venta(1, 5, null, null), 5L, 1L, "c@t.cr"))
            .isInstanceOf(PosValidacionException.class)
            .satisfies(e -> assertThat(((PosValidacionException) e).getCodigo())
                .isEqualTo(PosValidacionException.MONTO_RECIBIDO_INSUFICIENTE));
        sinEfectos();
    }

    @Test
    @DisplayName("F2-04: monto recibido negativo → 400")
    void recibidoNegativo() {
        assertThatThrownBy(() -> service.crearVenta(venta(1, -1, null, null), 5L, 1L, "c@t.cr"))
            .isInstanceOf(PosValidacionException.class);
        sinEfectos();
    }

    @Test
    @DisplayName("F2-04: recibido exacto, mayor o ausente se acepta")
    void recibidoSuficiente() {
        assertThat(service.crearVenta(venta(1, 5000, null, null), 5L, 1L, "c@t.cr").getTotalPedido()).isEqualTo(5000);
        assertThat(service.crearVenta(venta(1, 20000, null, null), 5L, 1L, "c@t.cr").getTotalPedido()).isEqualTo(5000);
        assertThat(service.crearVenta(venta(1, null, null, null), 5L, 1L, "c@t.cr").getTotalPedido()).isEqualTo(5000);
    }

    @Test
    @DisplayName("F2-04: el descuento baja el total, así que recibir menos que el subtotal pero igual al total pasa")
    void recibidoContraTotalConDescuento() {
        assertThat(service.crearVenta(venta(2, 9000, 1000, null), 5L, 1L, "c@t.cr").getTotalPedido()).isEqualTo(9000);
        assertThatThrownBy(() -> service.crearVenta(venta(2, 8999, 1000, null), 5L, 1L, "c@t.cr"))
            .isInstanceOf(PosValidacionException.class);
    }

    // ---- F2-05: descuento ----

    @Test
    @DisplayName("F2-05: descuento mayor al subtotal → 400, no se descuenta stock ni se guarda")
    void descuentoMayorAlSubtotal() {
        assertThatThrownBy(() -> service.crearVenta(venta(1, null, 99_999_999, null), 5L, 1L, "c@t.cr"))
            .isInstanceOf(PosValidacionException.class)
            .satisfies(e -> assertThat(((PosValidacionException) e).getCodigo())
                .isEqualTo(PosValidacionException.DESCUENTO));
        sinEfectos();
    }

    @Test
    @DisplayName("F2-05: descuento negativo → 400")
    void descuentoNegativo() {
        assertThatThrownBy(() -> service.crearVenta(venta(1, null, -10, null), 5L, 1L, "c@t.cr"))
            .isInstanceOf(PosValidacionException.class);
        sinEfectos();
    }

    @Test
    @DisplayName("F2-05: descuento igual al subtotal (100 %) y uno parcial se aceptan")
    void descuentoLimite() {
        assertThat(service.crearVenta(venta(1, null, 5000, null), 5L, 1L, "c@t.cr").getTotalPedido()).isZero();
        assertThat(service.crearVenta(venta(1, null, 1, null), 5L, 1L, "c@t.cr").getTotalPedido()).isEqualTo(4999);
    }

    @Test
    @DisplayName("F2-05: la cotización aplica la misma regla que la venta")
    void cotizarDescuentoMayor() {
        when(productoRepository.findById(10L)).thenReturn(Optional.of(producto));
        assertThatThrownBy(() -> service.cotizarCobro(venta(1, null, 6000, null), 1L))
            .isInstanceOf(PosValidacionException.class);
        assertThat(service.cotizarCobro(venta(1, null, 5000, null), 1L)).containsEntry("total", 0L);
    }

    // ---- F2-07: cliente de la cartera ----

    @Test
    @DisplayName("F2-07: clienteId de otro negocio → 404 con texto fijo, sin registrar la venta")
    void clienteDeOtroNegocio() {
        Usuario ajeno = new Usuario();
        ajeno.setId(1027L);
        when(usuarioRepository.findById(1027L)).thenReturn(Optional.of(ajeno));
        when(crmAccessGuard.clientePerteneceAEmpresa(ajeno, 1L)).thenReturn(false);
        assertThatThrownBy(() -> service.crearVenta(venta(1, null, null, 1027L), 5L, 1L, "c@t.cr"))
            .isInstanceOf(com.hotclick.exception.RecursoNoEncontradoException.class)
            .hasMessageContaining("Cliente no encontrado");
        sinEfectos();
    }

    @Test
    @DisplayName("F2-07: clienteId inexistente responde igual que el ajeno (no revela ids)")
    void clienteInexistente() {
        when(usuarioRepository.findById(555L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.crearVenta(venta(1, null, null, 555L), 5L, 1L, "c@t.cr"))
            .isInstanceOf(com.hotclick.exception.RecursoNoEncontradoException.class)
            .hasMessageContaining("Cliente no encontrado");
        sinEfectos();
    }

    @Test
    @DisplayName("F2-07: cliente de la cartera del negocio se asocia a la venta")
    void clienteDeLaCartera() {
        Usuario propio = new Usuario();
        propio.setId(300L);
        propio.setNombre("Cliente propio");
        when(usuarioRepository.findById(300L)).thenReturn(Optional.of(propio));
        when(crmAccessGuard.clientePerteneceAEmpresa(propio, 1L)).thenReturn(true);
        Pedido p = service.crearVenta(venta(1, null, null, 300L), 5L, 1L, "c@t.cr");
        assertThat(p.getUsuarioFinal().getId()).isEqualTo(300L);
    }

    @Test
    @DisplayName("F2-07: clienteId = mostrador sigue permitido (venta sin cliente)")
    void clienteMostradorExplicito() {
        Pedido p = service.crearVenta(venta(1, null, null, Constants.ID_USUARIO_MOSTRADOR), 5L, 1L, "c@t.cr");
        assertThat(p.getUsuarioFinal().getId()).isEqualTo(Constants.ID_USUARIO_MOSTRADOR);
    }
}
