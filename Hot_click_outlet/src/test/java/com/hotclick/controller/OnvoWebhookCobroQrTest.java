package com.hotclick.controller;

import com.hotclick.service.pedido.CobroQrRepartidorService.ResultadoWebhook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** M-QR: respuesta del webhook para una sesión de cobro por QR del repartidor. */
@DisplayName("M-QR: webhook checkout-session.succeeded de un cobro por QR")
class OnvoWebhookCobroQrTest {

    private static int estado(ResultadoWebhook r) {
        return OnvoWebhookController.respuestaCobroQr(r, "checkout-session.succeeded").getStatusCode().value();
    }

    @Test
    @DisplayName("pagado, duplicado o en conflicto (ya registrado para reembolso): 200; sin verificar: 409; ONVO caído: 503")
    void respuestas() {
        assertThat(estado(ResultadoWebhook.PAGADO)).isEqualTo(200);
        assertThat(estado(ResultadoWebhook.DUPLICADO)).isEqualTo(200);
        assertThat(estado(ResultadoWebhook.CONFLICTO)).isEqualTo(200);
        assertThat(estado(ResultadoWebhook.NO_PAGADO)).isEqualTo(409);
        assertThat(estado(ResultadoWebhook.DATOS_DISTINTOS)).isEqualTo(409);
        assertThat(estado(ResultadoWebhook.NO_CONSULTABLE)).isEqualTo(503);
    }
}
