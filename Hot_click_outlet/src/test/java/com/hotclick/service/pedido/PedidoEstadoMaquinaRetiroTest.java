package com.hotclick.service.pedido;

import com.hotclick.utils.Constants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Retiro en tienda: el botón «Pedido recibido por el cliente» manda {@code PUT /pedidos/{id}/estado} con ENTREGADO.
 * La máquina de estados tiene que aceptarlo desde los estados con pago confirmado y rechazarlo sin pago
 * (el efectivo al retirar va por {@code PedidoService}, no por esta tabla).
 */
class PedidoEstadoMaquinaRetiroTest {

    @ParameterizedTest
    @ValueSource(strings = {
        Constants.PEDIDO_PAGADO, Constants.PEDIDO_CONFIRMADO, Constants.PEDIDO_PREPARANDO,
        Constants.PEDIDO_EN_PREPARACION, Constants.PEDIDO_LISTO_RETIRO})
    void conPagoConfirmadoSePuedeEntregar(String actual) {
        assertThat(PedidoEstadoMaquina.permitida(actual, Constants.PEDIDO_ENTREGADO)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        Constants.PEDIDO_PENDIENTE, Constants.PEDIDO_PENDIENTE_COMPROBANTE, Constants.PEDIDO_PENDIENTE_APROBACION})
    void sinPagoNoSeEntregaPorLaTabla(String actual) {
        assertThatThrownBy(() -> PedidoEstadoMaquina.verificarTransicion(actual, Constants.PEDIDO_ENTREGADO))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("primero hay que confirmar el pago");
    }

    @Test
    void entregadoEsIdempotenteYCanceladoEsFinal() {
        assertThat(PedidoEstadoMaquina.permitida(Constants.PEDIDO_ENTREGADO, Constants.PEDIDO_ENTREGADO)).isTrue();
        assertThat(PedidoEstadoMaquina.permitida(Constants.PEDIDO_CANCELADO, Constants.PEDIDO_ENTREGADO)).isFalse();
    }
}
