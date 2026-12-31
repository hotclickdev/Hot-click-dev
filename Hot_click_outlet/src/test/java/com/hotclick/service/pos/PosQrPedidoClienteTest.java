package com.hotclick.service.pos;

import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.PosQrSesion;
import com.hotclick.model.Producto;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.PosQrSesionRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.StockService;
import com.hotclick.service.TelegramNotificacionClienteService;
import com.hotclick.service.TurnoCajaService;
import com.hotclick.service.VentaAvisoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Pedido POS QR: productos y usuario")
class PosQrPedidoClienteTest {

    @Mock UsuarioRepository usuarioRepo;
    @Mock ClienteMostradorResolver clienteMostradorResolver;

    @org.junit.jupiter.api.BeforeEach
    void mostradorDelegaAlRepo() {
        org.mockito.Mockito.lenient().when(clienteMostradorResolver.mostrador())
            .thenAnswer(i -> usuarioRepo.findById(Constants.ID_USUARIO_MOSTRADOR).orElseThrow());
    }
    @Mock BodegaRepository bodegaRepo;
    @Mock ProductoRepository productoRepo;
    @Mock PedidoRepository pedidoRepo;
    @Mock PosQrSesionRepository posQrRepo;
    @Mock StockService stockService;
    @Mock TurnoCajaService turnoCajaService;
    @Mock TelegramNotificacionClienteService telegramNotificacionClienteService;
    @Mock PosQrSessionService sessionService;
    @Mock PosQrStockReserva stockReserva;
    @Mock VentaAvisoService ventaAvisoService;
    @Mock PosSinpeOnvoService sinpeOnvo;
    @Mock com.hotclick.controller.crm.CrmAccessGuard crmAccessGuard;
    @InjectMocks PosQrPedidoFactory factory;

    @Test
    @DisplayName("El pedido lleva los productos del QR y el cliente elegido, no el emprendedor como comprador")
    void pedidoConProductosYClienteElegido() {
        Usuario emprendedor = usuario(7L, "Ana Emprendedora", "ana@tienda.cr");
        Usuario cliente     = usuario(42L, "Carlos", "carlos@mail.cr");
        Empresa empresa     = empresa(1L);
        Bodega bodega       = bodega(3L, empresa);
        Producto mouse      = producto(10L, "Mouse", 5, 1000);

        PosQrSesion sesion = new PosQrSesion();
        sesion.setEmpresa(empresa);
        sesion.setUsuario(emprendedor);
        sesion.setClienteId(42L);
        sesion.setBodegaId(3L);
        sesion.setTotal(10_000);
        sesion.setItemsJson("[{\"productoId\":\"10\",\"cantidad\":2,\"precioUnitario\":5000,\"nombre\":\"Mouse\"}]");

        when(sessionService.getMapper()).thenReturn(new com.fasterxml.jackson.databind.ObjectMapper());
        when(usuarioRepo.findById(42L)).thenReturn(Optional.of(cliente));
        when(crmAccessGuard.clientePerteneceAEmpresa(cliente, 1L)).thenReturn(true);
        when(bodegaRepo.findById(3L)).thenReturn(Optional.of(bodega));
        mouse.setEmpresa(empresa);
        when(productoRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(mouse));
        when(productoRepo.findEmpresaIdById(10L)).thenReturn(Optional.of(empresa.getId())); // BAJO-1 (#428): dueño sin lock
        when(stockReserva.bloquear(any(), any())).thenReturn(java.util.Map.of(10L, mouse));
        when(pedidoRepo.save(any(Pedido.class))).thenAnswer(inv -> {
            Pedido p = inv.getArgument(0);
            p.setId(88L);
            return p;
        });

        factory.crearPedidoPOS(sesion, "TARJETA");

        ArgumentCaptor<Pedido> cap = ArgumentCaptor.forClass(Pedido.class);
        verify(pedidoRepo).save(cap.capture());
        Pedido pedido = cap.getValue();
        assertThat(pedido.getUsuarioFinal().getId()).isEqualTo(42L);
        assertThat(pedido.getUsuarioFinal().getId()).isNotEqualTo(emprendedor.getId());
        assertThat(pedido.getNotas()).contains("Ana Emprendedora");
        assertThat(pedido.getItems()).hasSize(1);
        assertThat(pedido.getItems().get(0).getCantidad()).isEqualTo(2);
        assertThat(pedido.getTotalPedido()).isEqualTo(10_000);
        assertThat(sesion.getEstado()).isEqualTo("PAGADO");
        verify(telegramNotificacionClienteService).notificarVenta(
            eq(1L), anyString(), eq(10_000), eq("TARJETA"), eq("Carlos"), eq("POS"));
        verify(stockService).descontarPorVentaPOS(eq(mouse), eq(2), anyString(), eq("ana@tienda.cr"));
    }

    @Test
    @DisplayName("MEDIO 4: el pedido registra el precio y total cobrados aunque el producto haya cambiado de precio")
    void registraLoCobrado() {
        Usuario cajero = usuario(7L, "Ana", "ana@tienda.cr");
        Empresa empresa = empresa(1L);
        Producto mouse = producto(10L, "Mouse", 5, 1000);
        mouse.setPrecioVenta(7_000);
        PosQrSesion sesion = new PosQrSesion();
        sesion.setEmpresa(empresa);
        sesion.setUsuario(cajero);
        sesion.setBodegaId(3L);
        sesion.setTotal(10_000);
        sesion.setItemsJson("[{\"productoId\":10,\"cantidad\":2,\"precioUnitario\":5000}]");
        when(sessionService.getMapper()).thenReturn(new com.fasterxml.jackson.databind.ObjectMapper());
        when(usuarioRepo.findById(Constants.ID_USUARIO_MOSTRADOR)).thenReturn(Optional.of(usuario(999L, "Mostrador", "m@x.test")));
        when(bodegaRepo.findById(3L)).thenReturn(Optional.of(bodega(3L, empresa)));
        mouse.setEmpresa(empresa);
        when(productoRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(mouse));
        when(productoRepo.findEmpresaIdById(10L)).thenReturn(Optional.of(empresa.getId())); // BAJO-1 (#428): dueño sin lock
        when(stockReserva.bloquear(any(), any())).thenReturn(java.util.Map.of(10L, mouse));
        when(pedidoRepo.save(any(Pedido.class))).thenAnswer(inv -> inv.getArgument(0));

        factory.crearPedidoPOS(sesion, "SINPE");

        ArgumentCaptor<Pedido> cap = ArgumentCaptor.forClass(Pedido.class);
        verify(pedidoRepo).save(cap.capture());
        assertThat(cap.getValue().getItems().get(0).getPrecioUnitarioMomento()).isEqualTo(5_000);
        assertThat(cap.getValue().getTotalPedido()).isEqualTo(10_000);
    }

    @Test
    @DisplayName("P-04: venta POS SINPE ONVO con llave de prueba crea el pedido con es_prueba=true")
    void sinpeOnvoLlavePruebaMarcaPedido() {
        Usuario cajero = usuario(7L, "Ana", "ana@tienda.cr");
        Empresa empresa = empresa(1L);
        Producto mouse = producto(10L, "Mouse", 5, 1000);
        PosQrSesion sesion = new PosQrSesion();
        sesion.setEmpresa(empresa);
        sesion.setUsuario(cajero);
        sesion.setBodegaId(3L);
        sesion.setTotal(10_000);
        sesion.setStripeSessionId("ONVOPI:pi_9");
        sesion.setItemsJson("[{\"productoId\":10,\"cantidad\":2,\"precioUnitario\":5000}]");
        when(sessionService.getMapper()).thenReturn(new com.fasterxml.jackson.databind.ObjectMapper());
        when(usuarioRepo.findById(Constants.ID_USUARIO_MOSTRADOR)).thenReturn(Optional.of(usuario(999L, "Mostrador", "m@x.test")));
        when(bodegaRepo.findById(3L)).thenReturn(Optional.of(bodega(3L, empresa)));
        mouse.setEmpresa(empresa);
        when(productoRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(mouse));
        when(productoRepo.findEmpresaIdById(10L)).thenReturn(Optional.of(empresa.getId())); // BAJO-1 (#428): dueño sin lock
        when(stockReserva.bloquear(any(), any())).thenReturn(java.util.Map.of(10L, mouse));
        when(pedidoRepo.save(any(Pedido.class))).thenAnswer(inv -> inv.getArgument(0));
        when(sinpeOnvo.esCobroDePrueba(sesion)).thenReturn(true);

        factory.crearPedidoPOS(sesion, "SINPE");

        ArgumentCaptor<Pedido> cap = ArgumentCaptor.forClass(Pedido.class);
        verify(pedidoRepo).save(cap.capture());
        assertThat(cap.getValue().isEsPrueba()).isTrue();
    }

    @Test
    @DisplayName("MEDIO 4: sin precio cobrado en la sesión no se inventa uno; total = lo cobrado")
    void sinSnapshotFallaCerrado() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> PosQrPedidoFactory.precioCobrado(java.util.Map.of(), 1L))
            .isInstanceOf(IllegalStateException.class);
        var t = PosQrPedidoFactory.totalesCobrados(new PosQrPedidoFactory.TotalesQr(900, 100), 1000, "tokenx");
        assertThat(t.totalPedido()).isEqualTo(1000);
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            PosQrPedidoFactory.totalesCobrados(new PosQrPedidoFactory.TotalesQr(900, 100), null, "tokenx"))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("ALTO 2: si al confirmar falta stock no se crea pedido y la sesión queda PAGADO con reembolso pendiente")
    void sinStockMarcaReembolso() {
        Empresa empresa = empresa(1L);
        Producto mouse = producto(10L, "Mouse", 1, 1000);
        PosQrSesion sesion = new PosQrSesion();
        sesion.setId(5L);
        sesion.setEmpresa(empresa);
        sesion.setUsuario(usuario(7L, "Ana", "ana@tienda.cr"));
        sesion.setBodegaId(3L);
        sesion.setTotal(10_000);
        sesion.setItemsJson("[{\"productoId\":10,\"cantidad\":2,\"precioUnitario\":5000}]");
        when(sessionService.getMapper()).thenReturn(new com.fasterxml.jackson.databind.ObjectMapper());
        when(usuarioRepo.findById(Constants.ID_USUARIO_MOSTRADOR)).thenReturn(Optional.of(usuario(999L, "Mostrador", "m@x.test")));
        when(bodegaRepo.findById(3L)).thenReturn(Optional.of(bodega(3L, empresa)));
        when(stockReserva.bloquear(any(), any())).thenReturn(java.util.Map.of(10L, mouse));

        factory.crearPedidoPOS(sesion, "SINPE");

        verify(stockReserva).liberar(eq(sesion), any());
        verify(pedidoRepo, org.mockito.Mockito.never()).save(any(Pedido.class));
        verify(posQrRepo).marcarReembolsoPendiente(eq(5L), any());
        assertThat(sesion.getEstado()).isEqualTo(PosQrSesion.ESTADO_REEMBOLSO_PENDIENTE);
        verify(turnoCajaService, org.mockito.Mockito.never()).actualizarTotales(any(), any(), any());
        verify(telegramNotificacionClienteService, org.mockito.Mockito.never()).notificarVenta(any(), any(), any(), any(), any(), any());
        assertThat(sesion.isReembolsoPendiente()).isTrue();
        assertThat(sesion.getPedidoId()).isNull();
    }

    @Test
    @DisplayName("Sin cliente en el POS usa mostrador")
    void sinClienteUsaMostrador() {
        when(usuarioRepo.findById(Constants.ID_USUARIO_MOSTRADOR))
            .thenReturn(Optional.of(usuario(999L, "Mostrador", "pos@hotclick.lat")));
        Usuario cliente = factory.resolverCliente(null, 1L);
        assertThat(cliente.getId()).isEqualTo(999L);
    }

    @Test
    @DisplayName("Cliente de la cartera: la venta QR queda a su nombre")
    void clientePropioSeConserva() {
        Usuario propio = usuario(42L, "Carlos", "carlos@mail.cr");
        when(usuarioRepo.findById(42L)).thenReturn(Optional.of(propio));
        when(crmAccessGuard.clientePerteneceAEmpresa(propio, 1L)).thenReturn(true);
        assertThat(factory.resolverCliente(42L, 1L)).isSameAs(propio);
    }

    @Test
    @DisplayName("Cliente de otro negocio: no se cuelga la venta, usa mostrador")
    void clienteAjenoUsaMostrador() {
        Usuario ajeno = usuario(77L, "Ajeno", "ajeno@otro.cr");
        when(usuarioRepo.findById(77L)).thenReturn(Optional.of(ajeno));
        when(crmAccessGuard.clientePerteneceAEmpresa(ajeno, 1L)).thenReturn(false);
        when(usuarioRepo.findById(Constants.ID_USUARIO_MOSTRADOR))
            .thenReturn(Optional.of(usuario(999L, "Mostrador", "pos@hotclick.lat")));
        assertThat(factory.resolverCliente(77L, 1L).getId()).isEqualTo(999L);
    }

    @Test
    @DisplayName("Cliente inexistente: usa mostrador")
    void clienteInexistenteUsaMostrador() {
        when(usuarioRepo.findById(555L)).thenReturn(Optional.empty());
        when(usuarioRepo.findById(Constants.ID_USUARIO_MOSTRADOR))
            .thenReturn(Optional.of(usuario(999L, "Mostrador", "pos@hotclick.lat")));
        assertThat(factory.resolverCliente(555L, 1L).getId()).isEqualTo(999L);
    }

    private static Usuario usuario(Long id, String nombre, String correo) {
        Usuario u = new Usuario();
        u.setId(id);
        u.setNombre(nombre);
        u.setCorreo(correo);
        return u;
    }

    private static Empresa empresa(Long id) {
        Empresa e = new Empresa();
        e.setId(id);
        return e;
    }

    private static Bodega bodega(Long id, Empresa empresa) {
        Bodega b = new Bodega();
        b.setId(id);
        b.setEmpresa(empresa);
        return b;
    }

    private static Producto producto(Long id, String nombre, int stock, int costo) {
        Producto p = new Producto();
        p.setId(id);
        p.setNombreProducto(nombre);
        p.setStockActual(stock);
        p.setStockReservado(0);
        p.setPrecioCompra(costo);
        p.setPrecioVenta(5_000);
        return p;
    }
}
