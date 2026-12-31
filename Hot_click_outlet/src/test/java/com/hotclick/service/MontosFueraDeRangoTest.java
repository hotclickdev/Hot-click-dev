package com.hotclick.service;

import com.hotclick.dto.CrearPedidoRequest;
import com.hotclick.dto.ManualPedidoDTO;
import com.hotclick.dto.PaymentCheckoutRequest;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.dto.VentaRequestDTO;
import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.ClientIpResolver;
import com.hotclick.service.TurnstileFormGuard;
import com.hotclick.service.payment.GuestCheckoutGuard;
import com.hotclick.service.payment.StockReservationService;
import com.hotclick.service.pedido.PedidoManualFactory;
import com.hotclick.utils.Constants;
import jakarta.validation.Validation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@DisplayName("Montos y cantidades fuera de rango")
class MontosFueraDeRangoTest {

    private static final Long EMPRESA = 10L;

    private static Producto producto(int precio, int costo) {
        Producto p = new Producto();
        p.setId(1L);
        p.setNombreProducto("P");
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(true);
        p.setEsPersonalizado(true);
        p.setStockActual(5);
        p.setStockReservado(0);
        p.setPrecioVenta(precio);
        p.setPrecioCompra(costo);
        Empresa e = new Empresa();
        e.setId(EMPRESA);
        p.setEmpresa(e);
        return p;
    }

    private static PaymentCheckoutRequest.ItemDTO item(int cantidad) {
        PaymentCheckoutRequest.ItemDTO i = new PaymentCheckoutRequest.ItemDTO();
        i.setProductoId(1L);
        i.setCantidad(cantidad);
        return i;
    }

    private static StockReservationService reserva(Producto p) {
        ProductoRepository repo = mock(ProductoRepository.class);
        when(repo.findAllByIdsForUpdate(anyList())).thenReturn(List.of(p));
        StockReservationService s = new StockReservationService();
        ReflectionTestUtils.setField(s, "productoRepository", repo);
        return s;
    }

    @Test
    void checkoutRechazaUnaLineaQueNoCabe() {
        var s = reserva(producto(10_000, 0));
        assertThatThrownBy(() -> s.reserveForCheckout(List.of(item(500_000))))
            .isInstanceOf(IllegalStateException.class).hasMessage("Monto fuera de rango");
        assertThat(s.reserveForCheckout(List.of(item(2))).subtotal()).isEqualTo(20_000);
    }

    @Test
    void checkoutRechazaLaSumaQueNoCabe() {
        var s = reserva(producto(10_000, 0));
        assertThatThrownBy(() -> s.reserveForCheckout(List.of(item(150_000), item(150_000))))
            .isInstanceOf(IllegalStateException.class).hasMessage("Monto fuera de rango");
    }

    @Test
    void cantidadPorLineaTieneTope() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var v = factory.getValidator();
            assertThat(v.validate(item(CrearPedidoRequest.MAX_CANTIDAD))).isEmpty();
            assertThat(v.validate(item(CrearPedidoRequest.MAX_CANTIDAD + 1))).hasSize(1);
            ManualPedidoDTO.ItemDTO manual = new ManualPedidoDTO.ItemDTO();
            manual.setProductoId(1L);
            manual.setPrecioUnitario(1);
            manual.setCantidad(CrearPedidoRequest.MAX_CANTIDAD + 1);
            assertThat(v.validate(manual)).hasSize(1);
            ManualPedidoDTO dto = new ManualPedidoDTO();
            dto.setCostoEnvio(-1);
            assertThat(v.validateProperty(dto, "costoEnvio")).hasSize(1);
        }
    }

    @Test
    void topeDeInvitadoSumaPorProducto() {
        var guard = new GuestCheckoutGuard(mock(TurnstileFormGuard.class), mock(ClientIpResolver.class),
            mock(PedidoRepository.class));
        PaymentCheckoutRequest req = new PaymentCheckoutRequest();
        req.setItems(List.of(item(2), item(2)));
        var r = guard.ejecutar(req, new MockHttpServletRequest(),
            () -> ResponseEntity.ok(ResponseDTO.success("ok", null)));
        assertThat(r.getStatusCode().value()).isEqualTo(429);
    }

    @Test
    void pedidoManualRechazaLoQueNoCabe() {
        var usuarios = mock(UsuarioRepository.class);
        var bodegas = mock(BodegaRepository.class);
        var productos = mock(ProductoRepository.class);
        var pedidos = mock(PedidoRepository.class);
        Usuario u = new Usuario();
        u.setId(2L);
        when(usuarios.findById(2L)).thenReturn(Optional.of(u));
        when(usuarios.esClienteDeEmpresa(2L, EMPRESA)).thenReturn(true);
        when(bodegas.findByEmpresaIdAndEstadoOrderByFechaCreacionAsc(EMPRESA, Constants.ESTADO_ACTIVO))
            .thenReturn(List.of(new Bodega()));
        Producto p = producto(10_000, 0);
        when(productos.findAllById(anyList())).thenReturn(List.of(p));
        var factory = new PedidoManualFactory();
        ReflectionTestUtils.setField(factory, "usuarioRepository", usuarios);
        ReflectionTestUtils.setField(factory, "bodegaRepository", bodegas);
        ReflectionTestUtils.setField(factory, "productoRepository", productos);
        ReflectionTestUtils.setField(factory, "pedidoRepository", pedidos);
        ManualPedidoDTO.ItemDTO linea = new ManualPedidoDTO.ItemDTO();
        linea.setProductoId(1L);
        linea.setCantidad(500_000);
        linea.setPrecioUnitario(10_000);
        ManualPedidoDTO dto = new ManualPedidoDTO();
        dto.setUsuarioId(2L);
        dto.setMetodoPago("SINPE");
        dto.setItems(List.of(linea));

        assertThatThrownBy(() -> factory.crearPedidoManual(dto, p.getEmpresa()))
            .isInstanceOf(IllegalStateException.class).hasMessage("Monto fuera de rango");
        verifyNoInteractions(pedidos);
    }

    @Test
    void ventaRechazaEnvioQueNoCabeEnElTotal() {
        var productos = mock(ProductoRepository.class);
        var empresas = mock(EmpresaRepository.class);
        var bodegas = mock(BodegaRepository.class);
        var usuarios = mock(UsuarioRepository.class);
        var pedidos = mock(PedidoService.class);
        Producto p = producto(1_000, 0);
        when(empresas.findById(EMPRESA)).thenReturn(Optional.of(p.getEmpresa()));
        when(usuarios.findByCorreo("caja@test.cr")).thenReturn(Optional.of(new Usuario()));
        when(bodegas.findByEmpresaIdAndEstadoOrderByFechaCreacionAsc(EMPRESA, Constants.ESTADO_ACTIVO))
            .thenReturn(List.of(new Bodega()));
        when(productos.findEmpresaIdById(1L)).thenReturn(Optional.of(EMPRESA));
        when(productos.findByIdForUpdate(1L)).thenReturn(Optional.of(p));
        var service = new VentaService();
        ReflectionTestUtils.setField(service, "productoRepository", productos);
        ReflectionTestUtils.setField(service, "empresaRepository", empresas);
        ReflectionTestUtils.setField(service, "bodegaRepository", bodegas);
        ReflectionTestUtils.setField(service, "usuarioRepository", usuarios);
        ReflectionTestUtils.setField(service, "pedidoService", pedidos);
        ReflectionTestUtils.setField(service, "stockService", mock(StockService.class));
        VentaRequestDTO.ItemVentaDTO linea = new VentaRequestDTO.ItemVentaDTO();
        linea.setProductoId(1L);
        linea.setCantidad(1);
        VentaRequestDTO dto = new VentaRequestDTO();
        dto.setItems(List.of(linea));
        dto.setCostoEnvio(Integer.MAX_VALUE);

        assertThatThrownBy(() -> service.crearVenta(dto, "caja@test.cr", EMPRESA))
            .isInstanceOf(IllegalStateException.class).hasMessage("Monto fuera de rango");
        verifyNoInteractions(pedidos);
    }
}
