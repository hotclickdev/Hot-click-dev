package com.hotclick.service.pos;

import com.hotclick.dto.PosVentaDTO;
import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.Producto;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.PropietarioGuard;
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
@DisplayName("PosVentaService — precios server-side")
class PosVentaServicePreciosTest {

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
    @Mock private PropietarioGuard propietarioGuard;

    @InjectMocks private PosVentaService service;

    private Empresa empresa;
    private Bodega bodega;
    private Producto producto;
    private Usuario cliente;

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
        com.hotclick.model.TurnoCaja turno = new com.hotclick.model.TurnoCaja();
        turno.setId(77L);
        turno.setEmpresa(empresa);
        when(turnoCajaService.getTurnoActivo(5L, 1L)).thenReturn(Optional.of(turno));
        when(turnoCajaService.bloquearTurno(77L)).thenReturn(turno);
        when(cacheManager.getCache(anyString())).thenReturn(null);
    }

    @Test
    @DisplayName("ignora precioUnitario del cliente y usa precioEfectivo")
    void ignoraPrecioCliente() {
        PosVentaDTO dto = new PosVentaDTO();
        dto.setMetodoPago("EFECTIVO");
        PosVentaDTO.Item item = new PosVentaDTO.Item();
        item.setProductoId(10L);
        item.setCantidad(1);
        item.setPrecioUnitario(1); // intento de manipulación
        dto.setItems(List.of(item));

        Pedido pedido = service.crearVenta(dto, 5L, 1L, "caja@test.cr");

        assertThat(pedido.getItems().get(0).getPrecioUnitarioMomento()).isEqualTo(5000);
        assertThat(pedido.getTotalPedido()).isEqualTo(5000);
        // A3: la venta queda ligada a su turno (para la regla de anulación del CAJERO).
        org.mockito.Mockito.verify(ventaTurnoRepository).save(org.mockito.ArgumentMatchers.argThat(
            vt -> Long.valueOf(99L).equals(vt.getPedidoId()) && Long.valueOf(77L).equals(vt.getTurnoId())));
    }

    @Test
    @DisplayName("descuento sin permiso → SecurityException")
    void descuentoSinPermiso_rechaza() {
        when(companyScope.hasAuthority("pos.descuento")).thenReturn(false);
        when(companyScope.isAdminIT()).thenReturn(false);

        PosVentaDTO dto = new PosVentaDTO();
        dto.setMetodoPago("EFECTIVO");
        dto.setDescuentoGlobal(1000);
        PosVentaDTO.Item item = new PosVentaDTO.Item();
        item.setProductoId(10L);
        item.setCantidad(1);
        dto.setItems(List.of(item));

        assertThatThrownBy(() -> service.crearVenta(dto, 5L, 1L, "caja@test.cr"))
            .isInstanceOf(SecurityException.class);
        verify(pedidoRepository, never()).save(any());
        verify(stockService, never()).descontarPorVentaPOS(any(), anyInt(), anyString(), anyString());
    }

    private PosVentaDTO ventaConDescuento(int descuento) {
        PosVentaDTO dto = new PosVentaDTO();
        dto.setMetodoPago("EFECTIVO");
        dto.setDescuentoGlobal(descuento);
        PosVentaDTO.Item item = new PosVentaDTO.Item();
        item.setProductoId(10L);
        item.setCantidad(1);
        dto.setItems(List.of(item));
        return dto;
    }

    @Test
    @DisplayName("H-45: el PROPIETARIO del negocio aplica descuento aunque no tenga pos.descuento")
    void descuentoDelPropietario_pasa() {
        Usuario duenio = new Usuario();
        duenio.setId(5L);
        when(companyScope.hasAuthority("pos.descuento")).thenReturn(false);
        when(companyScope.isAdminIT()).thenReturn(false);
        when(companyScope.isImpersonating()).thenReturn(false);
        when(companyScope.getCurrentUser()).thenReturn(duenio);
        when(propietarioGuard.esPropietario(duenio, 1L)).thenReturn(true);

        Pedido pedido = service.crearVenta(ventaConDescuento(1000), 5L, 1L, "dueno@test.cr");

        assertThat(pedido.getDescuentoTotal()).isEqualTo(1000);
        assertThat(pedido.getTotalPedido()).isEqualTo(4000);
    }

    @Test
    @DisplayName("H-45: quien no es propietario (ADMIN de equipo, EDITOR, CAJERO) sigue necesitando pos.descuento")
    void descuentoDeQuienNoEsPropietario_rechaza() {
        Usuario miembro = new Usuario();
        miembro.setId(6L);
        when(companyScope.hasAuthority("pos.descuento")).thenReturn(false);
        when(companyScope.isAdminIT()).thenReturn(false);
        when(companyScope.isImpersonating()).thenReturn(false);
        when(companyScope.getCurrentUser()).thenReturn(miembro);
        when(propietarioGuard.esPropietario(miembro, 1L)).thenReturn(false);

        assertThatThrownBy(() -> service.crearVenta(ventaConDescuento(1000), 5L, 1L, "equipo@test.cr"))
            .isInstanceOf(SecurityException.class);
        verify(pedidoRepository, never()).save(any());
    }

    @Test
    @DisplayName("H-45: una sesión de soporte (impersonación) no cuenta como dueño aunque la guarda diga que sí")
    void descuentoEnImpersonacion_rechaza() {
        Usuario duenio = new Usuario();
        duenio.setId(5L);
        when(companyScope.hasAuthority("pos.descuento")).thenReturn(false);
        when(companyScope.isAdminIT()).thenReturn(false);
        when(companyScope.isImpersonating()).thenReturn(true);
        when(companyScope.getCurrentUser()).thenReturn(duenio);
        when(propietarioGuard.esPropietario(duenio, 1L)).thenReturn(true);

        assertThatThrownBy(() -> service.crearVenta(ventaConDescuento(1000), 5L, 1L, "soporte@test.cr"))
            .isInstanceOf(SecurityException.class);
        verify(pedidoRepository, never()).save(any());

        // Con escritura habilitada en ese negocio, sí.
        when(propietarioGuard.esSoporteConEscritura(1L)).thenReturn(true);
        assertThat(service.crearVenta(ventaConDescuento(1000), 5L, 1L, "soporte@test.cr").getDescuentoTotal()).isEqualTo(1000);
    }
}
