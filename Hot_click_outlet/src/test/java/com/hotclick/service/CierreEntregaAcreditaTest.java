package com.hotclick.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("S-046: ENTREGADO y COMPLETADO acreditan la venta; el resto de estados no")
class CierreEntregaAcreditaTest {

    @Test
    @DisplayName("ENTREGADO y COMPLETADO cierran la entrega")
    void cierran() {
        assertThat(PedidoService.cierraEntrega(Constants.PEDIDO_ENTREGADO)).isTrue();
        assertThat(PedidoService.cierraEntrega(Constants.PEDIDO_COMPLETADO)).isTrue();
    }

    @Test
    @DisplayName("PAGADO, ENVIADO, CANCELADO y nulo no acreditan")
    void noCierran() {
        assertThat(PedidoService.cierraEntrega(Constants.PEDIDO_PAGADO)).isFalse();
        assertThat(PedidoService.cierraEntrega(Constants.PEDIDO_ENVIADO)).isFalse();
        assertThat(PedidoService.cierraEntrega(Constants.PEDIDO_CANCELADO)).isFalse();
        assertThat(PedidoService.cierraEntrega(null)).isFalse();
    }
}
