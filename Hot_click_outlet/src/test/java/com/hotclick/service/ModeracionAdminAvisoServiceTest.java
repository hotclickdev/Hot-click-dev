package com.hotclick.service;

import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("ModeracionAdminAvisoService — push ops fail-safe")
class ModeracionAdminAvisoServiceTest {

    @Mock TelegramService telegramService;
    @InjectMocks ModeracionAdminAvisoService service;

    @Test
    void avisarEmpresa_enviaTelegram() {
        service.avisarEmpresaPendiente(7L, "Tienda Test");
        verify(telegramService).enviar(contains("Negocio pendiente"));
    }

    @Test
    void avisarNuevaVenta_enviaTelegram() {
        Pedido pedido = new Pedido();
        pedido.setNumeroPedido("ORD-99");
        pedido.setTotalPedido(3500);
        pedido.setMetodoPago("TARJETA");
        pedido.setOrigen("WEB");
        Empresa empresa = new Empresa();
        empresa.setNombreComercial("Cafe CR");
        pedido.setEmpresa(empresa);

        service.avisarNuevaVenta(pedido);

        verify(telegramService).enviar(contains("NUEVA VENTA"));
        verify(telegramService).enviar(contains("ORD-99"));
    }

    @Test
    @DisplayName("M9: el aviso de venta no lleva datos del cliente (nombre, correo, teléfono) ni la etiqueta «Cliente»")
    void avisarNuevaVenta_sinDatosDelCliente() {
        Pedido pedido = new Pedido();
        pedido.setNumeroPedido("ORD-77");
        pedido.setTotalPedido(9900);
        pedido.setMetodoPago("SINPE");
        pedido.setOrigen("WEB");
        pedido.setClienteNombre("Canaria Cliente Prueba");
        pedido.setClienteTel("00000002");
        com.hotclick.model.Usuario comprador = new com.hotclick.model.Usuario();
        comprador.setNombre("Canario Comprador");
        comprador.setCorreo("canario.venta@example.invalid");
        pedido.setUsuarioFinal(comprador);
        Empresa empresa = new Empresa();
        empresa.setNombreComercial("Cafe CR");
        pedido.setEmpresa(empresa);

        service.avisarNuevaVenta(pedido);

        org.mockito.ArgumentCaptor<String> c = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(telegramService).enviar(c.capture());
        org.assertj.core.api.Assertions.assertThat(c.getValue())
            .contains("ORD-77")
            .doesNotContain("Canaria").doesNotContain("Canario").doesNotContain("Cliente")
            .doesNotContain("canario.venta").doesNotContain("example.invalid").doesNotContain("@")
            .doesNotContain("00000002")
            .doesNotContainPattern("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+");
    }

    @Test
    void telegramFalla_noPropaga() {
        doThrow(new RuntimeException("down")).when(telegramService).enviar(anyString());
        service.avisarPayout(1L, 2L, 5000L);
        verify(telegramService).enviar(contains("Retiro solicitado"));
    }

    @Test
    @DisplayName("Sin app.url configurada, el enlace usa el dominio por defecto y abre la pantalla de plataforma")
    void enlacePorDefecto_abrePantallaPlataforma() {
        service.avisarEmpresaPendiente(7L, "Tienda Test");

        org.mockito.ArgumentCaptor<String> c = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(telegramService).enviar(c.capture());
        org.assertj.core.api.Assertions.assertThat(c.getValue())
            .endsWith("https://hotclick.lat/plataforma/moderacion")
            .doesNotContain("/admin/");
    }

    @Test
    @DisplayName("Con app.url distinta (y con barra final), los avisos de bandeja usan esa base sin barra y su pantalla")
    void enlaces_usanAppUrlConfigurada() {
        ReflectionTestUtils.setField(service, "appUrl", "https://panel.example.test/");

        service.avisarEmpresaPendiente(7L, "Tienda Test");
        service.avisarReporteProducto(3L, "Silla");
        service.avisarPayout(1L, 2L, 5000L);
        service.avisarRecoleccion(9L, "Tienda Test");

        org.mockito.ArgumentCaptor<String> c = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(telegramService, times(4)).enviar(c.capture());
        org.assertj.core.api.Assertions.assertThat(c.getAllValues())
            .anySatisfy(m -> assertThat(m).endsWith("https://panel.example.test/plataforma/moderacion"))
            .anySatisfy(m -> assertThat(m).endsWith("/plataforma/moderacion/reportes"))
            .anySatisfy(m -> assertThat(m).endsWith("/plataforma/dinero/liquidaciones"))
            .anySatisfy(m -> assertThat(m).endsWith("/plataforma/operacion"))
            .allSatisfy(m -> assertThat(m).doesNotContain("hotclick.lat").doesNotContain("/admin/"));
    }

    @Test
    @DisplayName("El aviso de nueva venta usa app.url y abre /plataforma/pedidos")
    void enlaceVenta_usaAppUrl() {
        ReflectionTestUtils.setField(service, "appUrl", "https://panel.example.test");
        Pedido pedido = new Pedido();
        pedido.setNumeroPedido("ORD-10");
        pedido.setTotalPedido(5000);
        pedido.setEmpresa(new Empresa());

        service.avisarNuevaVenta(pedido);

        org.mockito.ArgumentCaptor<String> c = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(telegramService).enviar(c.capture());
        org.assertj.core.api.Assertions.assertThat(c.getValue())
            .endsWith("https://panel.example.test/plataforma/pedidos");
    }
}
