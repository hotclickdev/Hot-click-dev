package com.hotclick.service.pedido;

import com.hotclick.utils.Constants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Validación de la transición de estado de pedidos con envío por Correos. */
class PedidoEstadoMaquinaCorreosTest {

    private static final String E = Constants.PEDIDO_ENTREGADO;

    @ParameterizedTest
    @ValueSource(strings = {"ENVIO_NORMAL_GAM", "ENVIO_NORMAL_FUERA_GAM"})
    void negocioNoCierraPedidoDeCorreosSinGuia(String metodo) {
        assertThatThrownBy(() -> PedidoEstadoMaquina.verificarCierreManualCorreos(
            metodo, Constants.PEDIDO_PAGADO, E, null, false))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(PedidoEstadoMaquina.MENSAJE_CORREOS_SOLO_RASTREO);
    }

    @Test
    void negocioNoCierraPedidoDeCorreosEnviadoConGuia() {
        assertThatThrownBy(() -> PedidoEstadoMaquina.verificarCierreManualCorreos(
            "ENVIO_NORMAL_GAM", Constants.PEDIDO_ENVIADO, E, "RR123456789CR", false))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(PedidoEstadoMaquina.MENSAJE_CORREOS_SOLO_RASTREO);
    }

    @Test
    void adminNoCierraCorreosSinEnviarNiSinGuia() {
        assertThatThrownBy(() -> PedidoEstadoMaquina.verificarCierreManualCorreos(
            "ENVIO_NORMAL_GAM", Constants.PEDIDO_PAGADO, E, "RR123456789CR", true))
            .hasMessage(PedidoEstadoMaquina.MENSAJE_CORREOS_SIN_GUIA);
        assertThatThrownBy(() -> PedidoEstadoMaquina.verificarCierreManualCorreos(
            "ENVIO_NORMAL_GAM", Constants.PEDIDO_ENVIADO, E, " ", true))
            .hasMessage(PedidoEstadoMaquina.MENSAJE_CORREOS_SIN_GUIA);
    }

    @Test
    void adminCierraCorreosEnviadoConGuia() {
        assertThatCode(() -> PedidoEstadoMaquina.verificarCierreManualCorreos(
            "ENVIO_NORMAL_GAM", Constants.PEDIDO_ENVIADO, E, "RR123456789CR", true)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {Constants.ENVIO_RETIRO, Constants.ENVIO_PROPIO_NEGOCIO, "ENVIO_RAPIDO",
        Constants.ENVIO_ENCOMIENDA})
    void retiroYEnvioPropioSiguenIgual(String metodo) {
        assertThatCode(() -> PedidoEstadoMaquina.verificarCierreManualCorreos(
            metodo, Constants.PEDIDO_PAGADO, E, null, false)).doesNotThrowAnyException();
    }

    @Test
    void otrosEstadosYRepeticionNoSeToc() {
        assertThatCode(() -> {
            PedidoEstadoMaquina.verificarCierreManualCorreos(
                "ENVIO_NORMAL_GAM", Constants.PEDIDO_PAGADO, Constants.PEDIDO_PREPARANDO, null, false);
            PedidoEstadoMaquina.verificarCierreManualCorreos(
                "ENVIO_NORMAL_GAM", E, E, null, false);
        }).doesNotThrowAnyException();
        assertThat(PedidoEstadoMaquina.permitida(Constants.PEDIDO_ENVIADO, E)).isTrue();
    }
}
