package com.hotclick.service.pedido;

import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.model.RutaEntrega;
import com.hotclick.model.RutaEntregaPedido;
import com.hotclick.repository.RutaEntregaRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.pedido.AvisoNegocioRutaService.AvisoNegocio;
import com.hotclick.service.pedido.AvisoNegocioRutaService.PedidoAviso;
import com.hotclick.service.pedido.AvisoNegocioRutaService.ProductoAviso;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Avisar al negocio: cada aviso lleva solo los productos de ese negocio")
class AvisoNegocioRutaServiceTest {

    @Mock private RutaEntregaRepository rutaRepository;
    @Mock private RutaEntregaService rutaEntregaService;
    @Mock private CompanyScope companyScope;

    private AvisoNegocioRutaService service;
    private Empresa tiendaA;
    private Empresa tiendaB;

    @BeforeEach
    void armar() {
        service = new AvisoNegocioRutaService(rutaRepository, rutaEntregaService, companyScope);
        when(companyScope.isAdminIT()).thenReturn(true);
        when(companyScope.isImpersonating()).thenReturn(false);
        tiendaA = empresa(1L, "Tienda A", "00000001");
        tiendaB = empresa(2L, "Tienda B", null);
    }

    @Test
    @DisplayName("pedido con dos negocios: un aviso por negocio, sin productos ajenos y con el subtotal propio")
    void pedidoMixtoSeParte() {
        Pedido p = pedido(10L, "HC-10", tiendaA,
            item(producto("Camisa", tiendaA), 2, 10_000),
            item(producto("Gorra", tiendaB), 1, 4_000));
        when(rutaEntregaService.cobrarEfectivo(any())).thenReturn(16_500L);

        List<AvisoNegocio> avisos = conRuta(p);

        assertThat(avisos).hasSize(2);
        AvisoNegocio a = avisos.get(0);
        AvisoNegocio b = avisos.get(1);
        assertThat(a.nombre()).isEqualTo("Tienda A");
        assertThat(a.telefono()).isEqualTo("00000001");
        assertThat(nombres(a)).containsExactly("Camisa");
        assertThat(a.pedidos().get(0).cobrar()).isEqualTo(10_000);
        assertThat(nombres(b)).containsExactly("Gorra");
        assertThat(b.pedidos().get(0).cobrar()).isEqualTo(4_000);
        assertThat(b.telefono()).isNull();
        assertThat(b.pedidos().get(0).metodoPago()).isEqualTo(AvisoNegocioRutaService.PAGO_EFECTIVO);
    }

    @Test
    @DisplayName("pedido de un solo negocio: cobra lo mismo que el repartidor; pagado con tarjeta cobra 0")
    void unSoloNegocio() {
        Pedido efectivo = pedido(11L, "HC-11", tiendaA, item(producto("Camisa", tiendaA), 1, 10_000));
        Pedido tarjeta = pedido(12L, "HC-12", tiendaA, item(producto("Bolso", tiendaA), 1, 20_000));
        when(rutaEntregaService.cobrarEfectivo(efectivo)).thenReturn(12_500L);
        when(rutaEntregaService.cobrarEfectivo(tarjeta)).thenReturn(0L);

        List<AvisoNegocio> avisos = conRuta(efectivo, tarjeta);

        assertThat(avisos).hasSize(1);
        List<PedidoAviso> pedidos = avisos.get(0).pedidos();
        assertThat(pedidos).extracting(PedidoAviso::metodoPago)
            .containsExactly(AvisoNegocioRutaService.PAGO_EFECTIVO, AvisoNegocioRutaService.PAGO_PAGADO);
        assertThat(pedidos).extracting(PedidoAviso::cobrar).containsExactly(12_500L, 0L);
        assertThat(pedidos.get(0).direccion()).isEqualTo("San Pedro");
    }

    @Test
    @DisplayName("solo el admin de plataforma, sin impersonar")
    void soloAdmin() {
        when(companyScope.isImpersonating()).thenReturn(true);
        assertThatThrownBy(() -> service.avisosDeRuta(1L)).isInstanceOf(AccessDeniedException.class);
    }

    private List<AvisoNegocio> conRuta(Pedido... pedidos) {
        RutaEntrega ruta = new RutaEntrega();
        int orden = 1;
        for (Pedido p : pedidos) {
            RutaEntregaPedido parada = new RutaEntregaPedido();
            parada.setPedido(p);
            parada.setOrden(orden++);
            ruta.getParadas().add(parada);
        }
        when(rutaRepository.findById(5L)).thenReturn(Optional.of(ruta));
        return service.avisosDeRuta(5L).orElseThrow();
    }

    private static List<String> nombres(AvisoNegocio a) {
        return a.pedidos().stream().flatMap(p -> p.productos().stream()).map(ProductoAviso::nombre).toList();
    }

    private static Empresa empresa(Long id, String nombre, String telefono) {
        Empresa e = new Empresa();
        e.setId(id);
        e.setNombreComercial(nombre);
        e.setTelefonoEmpresa(telefono);
        return e;
    }

    private static Producto producto(String nombre, Empresa e) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setEmpresa(e);
        return p;
    }

    private static PedidoItem item(Producto prod, int cantidad, int subtotal) {
        PedidoItem i = new PedidoItem();
        i.setProducto(prod);
        i.setCantidad(cantidad);
        i.setSubtotalItem(subtotal);
        return i;
    }

    private static Pedido pedido(Long id, String numero, Empresa dueno, PedidoItem... items) {
        Pedido p = new Pedido();
        p.setId(id);
        p.setNumeroPedido(numero);
        p.setEmpresa(dueno);
        p.setDireccionEntrega("San Pedro");
        p.setItems(new ArrayList<>(List.of(items)));
        return p;
    }
}
