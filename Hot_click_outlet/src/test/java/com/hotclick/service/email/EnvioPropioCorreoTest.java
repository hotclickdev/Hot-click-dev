package com.hotclick.service.email;

import com.hotclick.model.Bodega;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.model.Usuario;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Envío propio en correos: «Gratis» solo si la tarifa es 0; el 2.º paquete del mismo viaje no dice «Gratis». */
class EnvioPropioCorreoTest {

    private final ConfirmacionPedidoEmailBuilder cliente = new ConfirmacionPedidoEmailBuilder();
    private final PedidoAdminEmailBuilder negocio = new PedidoAdminEmailBuilder();

    @BeforeEach
    void setUp() {
        EmailLayoutHelper layout = new EmailLayoutHelper();
        ReflectionTestUtils.setField(cliente, "layout", layout);
        ReflectionTestUtils.setField(negocio, "layout", layout);
    }

    private static Pedido pedido(int tarifaBodega, int costoEnvio) {
        Bodega b = new Bodega();
        b.setEnvioPropio(true);
        b.setEnvioPropioTarifaCrc(tarifaBodega);
        Producto prod = new Producto();
        prod.setNombreProducto("Lámpara");
        PedidoItem item = new PedidoItem();
        item.setProducto(prod); item.setCantidad(1); item.setSubtotalItem(10_000);
        Pedido p = new Pedido();
        p.setNumeroPedido("ORD-1");
        p.setSubtotal(10_000); p.setCostoEnvio(costoEnvio); p.setTotalPedido(10_000 + costoEnvio);
        p.setMetodoEnvio("ENVIO_PROPIO_NEGOCIO");
        p.setBodega(b);
        p.setItems(new ArrayList<>(List.of(item)));
        Usuario u = new Usuario(); u.setNombre("Ana");
        p.setUsuarioFinal(u);
        return p;
    }

    @Test
    void tarifaCobrada_muestraElMonto() {
        String html = cliente.buildConfirmacionPedido(pedido(3500, 3500), new Usuario());
        assertThat(html).contains("Envío del negocio").contains("₡3.500").doesNotContain("Gratis");
    }

    @Test
    void tarifaCero_diceGratis() {
        String html = cliente.buildConfirmacionPedido(pedido(0, 0), new Usuario());
        assertThat(html).contains("Gratis");
    }

    @Test
    void segundoPaqueteDelMismoViaje_noDiceGratis() {
        Pedido p = pedido(3500, 0);
        String html = cliente.buildConfirmacionPedido(p, new Usuario());
        assertThat(html).contains("Incluido en un solo viaje").doesNotContain("Gratis");
        assertThat(negocio.buildNuevoPedidoEmprendedor(p)).contains("una sola vez").doesNotContain("envío gratis");
    }

    @Test
    void correoDelNegocio_traeBloqueDeEntregaPropia() {
        String html = negocio.buildNuevoPedidoEmprendedor(pedido(3500, 3500));
        assertThat(html).contains("Entrega propia").contains("₡3.500 por el viaje").contains("Gestionar la entrega");
    }
}
