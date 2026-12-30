package com.hotclick.service.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.hotclick.model.Pedido;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Dinero al negocio: las ventas web con envío o retiro se acreditan al entregar, no al pagar")
class EsperarEntregaParaAcreditarTest {

    private static Pedido pedido(String metodoPago, String envio, String estado, String origen) {
        Pedido p = new Pedido();
        p.setMetodoPago(metodoPago);
        p.setMetodoEnvio(envio);
        p.setEstadoPedido(estado);
        p.setOrigen(origen);
        return p;
    }

    @Test
    @DisplayName("Tarjeta con envío, aún sin entregar: espera la entrega")
    void tarjetaConEnvioEspera() {
        assertThat(PaymentNotificationsFacade.esperarEntregaParaAcreditar(
            pedido("TARJETA", "ENVIO_NORMAL_GAM", Constants.PEDIDO_PAGADO, null))).isTrue();
    }

    @Test
    @DisplayName("Tarjeta con retiro en tienda, aún sin entregar: espera la entrega")
    void tarjetaConRetiroEspera() {
        assertThat(PaymentNotificationsFacade.esperarEntregaParaAcreditar(
            pedido("TARJETA", Constants.ENVIO_RETIRO, Constants.PEDIDO_PAGADO, null))).isTrue();
    }

    @Test
    @DisplayName("Ya entregado, POS o sin método de envío: se acredita al pagar como antes")
    void casosQueNoEsperan() {
        assertThat(PaymentNotificationsFacade.esperarEntregaParaAcreditar(
            pedido("TARJETA", "ENVIO_NORMAL_GAM", Constants.PEDIDO_ENTREGADO, null))).isFalse();
        assertThat(PaymentNotificationsFacade.esperarEntregaParaAcreditar(
            pedido("TARJETA", Constants.ENVIO_RETIRO, Constants.PEDIDO_PAGADO, "POS"))).isFalse();
        assertThat(PaymentNotificationsFacade.esperarEntregaParaAcreditar(
            pedido("TARJETA", null, Constants.PEDIDO_PAGADO, null))).isFalse();
    }

    @Test
    @DisplayName("Efectivo y contra entrega no esperan: AggregatorService ya decide qué acreditar")
    void efectivoNoEspera() {
        assertThat(PaymentNotificationsFacade.esperarEntregaParaAcreditar(
            pedido("EFECTIVO", "ENVIO_NORMAL_GAM", Constants.PEDIDO_PENDIENTE, null))).isFalse();
    }
}
