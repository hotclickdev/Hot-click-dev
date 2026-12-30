package com.hotclick.controller;

import com.hotclick.payment.OnvoPaymentProvider;
import com.hotclick.service.OnvoService;
import com.hotclick.service.pos.PosQrVentaService;
import com.hotclick.service.pos.PosTarjetaOnvoService.ResultadoWebhook;
import com.hotclick.service.suscripcion.OnvoBillingWebhookHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** PR 927 (B4): respuesta del webhook para el pago con tarjeta del QR de caja. */
@DisplayName("POS tarjeta ONVO: webhook checkout-session.succeeded")
class OnvoWebhookPosTarjetaTest {

    private static int estado(ResultadoWebhook r) {
        return OnvoWebhookController.respuestaTarjetaPos(r, "checkout-session.succeeded").getStatusCode().value();
    }

    @Test
    @DisplayName("pagado, duplicado o fuera de plazo (ya guardado para reembolso): 200; sin verificar: 409; ONVO caído: 503")
    void respuestas() {
        assertThat(estado(ResultadoWebhook.PAGADO)).isEqualTo(200);
        assertThat(estado(ResultadoWebhook.DUPLICADO)).isEqualTo(200);
        assertThat(estado(ResultadoWebhook.FUERA_DE_PLAZO)).isEqualTo(200);
        assertThat(estado(ResultadoWebhook.NO_PAGADO)).isEqualTo(409);
        assertThat(estado(ResultadoWebhook.DATOS_DISTINTOS)).isEqualTo(409);
        assertThat(estado(ResultadoWebhook.NO_CONSULTABLE)).isEqualTo(503);
        assertThat(estado(ResultadoWebhook.NO_ES_POS)).isEqualTo(200);
    }

    @Test
    @DisplayName("A1: el controlador pasa metadata.origen=pos-qr del cuerpo al servicio (true solo si viene)")
    void pasaOrigenPosQr() {
        OnvoService onvo = mock(OnvoService.class);
        OnvoPaymentProvider provider = mock(OnvoPaymentProvider.class);
        PosQrVentaService venta = mock(PosQrVentaService.class);
        OnvoBillingWebhookHandler billing = mock(OnvoBillingWebhookHandler.class);
        when(onvo.getWebhookSecret()).thenReturn("secreto-de-prueba");
        when(venta.confirmarTarjetaOnvoPorWebhook(anyString(), anyBoolean())).thenReturn(ResultadoWebhook.PAGADO);
        OnvoWebhookController c = new OnvoWebhookController(onvo, provider, venta, billing, new ObjectMapper());

        String conOrigen = "{\"type\":\"checkout-session.succeeded\",\"data\":{\"id\":\"cs_1\",\"metadata\":{\"origen\":\"pos-qr\"}}}";
        assertThat(c.recibirWebhookOnvo(conOrigen, "secreto-de-prueba").getStatusCode().value()).isEqualTo(200);
        verify(venta).confirmarTarjetaOnvoPorWebhook("cs_1", true);

        String sinOrigen = "{\"type\":\"checkout-session.succeeded\",\"data\":{\"id\":\"cs_2\"}}";
        c.recibirWebhookOnvo(sinOrigen, "secreto-de-prueba");
        verify(venta).confirmarTarjetaOnvoPorWebhook("cs_2", false);
        verify(provider, never()).procesarPagoVerificado(any(), eq("webhook"));
    }
}
