package com.hotclick.service.email;

import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.model.Usuario;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Piloto E1: los correos del pedido usan el nombre que escribió el comprador, no «Invitado». */
@DisplayName("Correos de pedido de invitado con su nombre")
class NombreCompradorCorreoTest {

    private static Pedido pedidoDeInvitado(String nombreEscrito) {
        Usuario invitado = new Usuario();
        invitado.setNombre("Invitado");
        invitado.setCorreo("comprador@example.com");
        Producto producto = new Producto();
        producto.setNombreProducto("Taza");
        PedidoItem item = new PedidoItem();
        item.setProducto(producto);
        item.setCantidad(1);
        item.setSubtotalItem(8000);
        Pedido pedido = new Pedido();
        pedido.setNumeroPedido("ORD-1");
        pedido.setSubtotal(8000);
        pedido.setTotalPedido(8000);
        pedido.setMetodoEnvio(Constants.ENVIO_RETIRO);
        pedido.setItems(new ArrayList<>(List.of(item)));
        pedido.setUsuarioFinal(invitado);
        pedido.setClienteNombre(nombreEscrito);
        return pedido;
    }

    private static <T> T conLayout(T builder) {
        ReflectionTestUtils.setField(builder, "layout", new EmailLayoutHelper());
        return builder;
    }

    @Test
    void confirmacionSaludaAlComprador() {
        Pedido pedido = pedidoDeInvitado("Ana Mora");

        String html = conLayout(new ConfirmacionPedidoEmailBuilder())
            .buildConfirmacionPedido(pedido, pedido.getUsuarioFinal());

        assertThat(html).contains("¡Gracias por tu compra, Ana!").doesNotContain("Invitado");
    }

    @Test
    void elNegocioYSoporteVenElNombreCompletoEscapado() {
        PedidoAdminEmailBuilder builder = conLayout(new PedidoAdminEmailBuilder());
        Pedido pedido = pedidoDeInvitado("Ana <b>Mora</b>");

        for (String html : List.of(builder.buildNuevoPedidoEmprendedor(pedido), builder.buildNuevoPedidoAdminIT(pedido))) {
            assertThat(html).contains("Ana &lt;b&gt;Mora&lt;/b&gt;").doesNotContain("<b>Mora</b>").doesNotContain("Invitado");
        }
    }

    @Test
    void entregaYCancelacionSaludanPorElNombreEscrito() {
        Pedido pedido = pedidoDeInvitado("Ana Mora");

        assertThat(EntregaCorreoDatos.de(pedido, null).nombreComprador()).isEqualTo("Ana");
        assertThat(conLayout(new PedidoCanceladoEmailBuilder())
            .buildCanceladoPorComprador(pedido, pedido.getUsuarioFinal())).contains("Hola, Ana.");
    }

    @Test
    void pedidoAnteriorSinNombreSigueComoAntes() {
        assertThat(EntregaCorreoDatos.de(pedidoDeInvitado(null), null).nombreComprador()).isEqualTo("Invitado");
    }
}
