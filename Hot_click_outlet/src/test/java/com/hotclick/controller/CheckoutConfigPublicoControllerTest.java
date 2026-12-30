package com.hotclick.controller;

import com.hotclick.service.envio.ContraEntregaPolitica;
import com.hotclick.service.payment.GuestCheckoutGuard;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CheckoutConfigPublicoControllerTest {

    @Test
    void publicaMaxUnidadesSinDatosSensibles() {
        ContraEntregaPolitica politica = mock(ContraEntregaPolitica.class);
        GuestCheckoutGuard guard = mock(GuestCheckoutGuard.class);
        when(politica.habilitada()).thenReturn(true);
        when(guard.getMaxPorProducto()).thenReturn(3);

        var body = new CheckoutConfigPublicoController(politica, guard).config(new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest())).getBody();

        assertThat(body).containsEntry("maxUnidadesPorProducto", 3).containsEntry("contraEntregaNormal", true);
        assertThat(body.keySet()).containsExactlyInAnyOrder(
            "contraEntregaNormal", "maxUnidadesPorProducto", "pagoPorTienda", "sinpeManual", "sinpeDestino", "tarjetaOnvo");
        assertThat(body).containsEntry("sinpeDestino", "");
        assertThat(body).containsEntry("pagoPorTienda", false);
        assertThat(body).containsEntry("sinpeManual", false);
    }

    @Test
    void sinpeManualSaleDeLaConfiguracionYSoloEsBooleano() {
        ContraEntregaPolitica politica = mock(ContraEntregaPolitica.class);
        GuestCheckoutGuard guard = mock(GuestCheckoutGuard.class);
        var on = new CheckoutConfigPublicoController(politica, guard, false, true).conSinpeDestino("DESTINO_ONVO_PRUEBA").config(new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest())).getBody();
        var off = new CheckoutConfigPublicoController(politica, guard, false, false).config(new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest())).getBody();
        assertThat(on).containsEntry("sinpeManual", true);
        assertThat(off).containsEntry("sinpeManual", false);
        assertThat(on.get("sinpeManual")).isInstanceOf(Boolean.class);
    }

    @Test
    void pagoPorTiendaSaleDeLaConfiguracion() {
        ContraEntregaPolitica politica = mock(ContraEntregaPolitica.class);
        GuestCheckoutGuard guard = mock(GuestCheckoutGuard.class);
        var body = new CheckoutConfigPublicoController(politica, guard, true).config(new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest())).getBody();
        assertThat(body).containsEntry("pagoPorTienda", true);
    }

    @Test
    void tarjetaOnvoFailClosed() {
        ContraEntregaPolitica politica = mock(ContraEntregaPolitica.class);
        GuestCheckoutGuard guard = mock(GuestCheckoutGuard.class);
        assertThat(new CheckoutConfigPublicoController(politica, guard).config(new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest())).getBody()).containsEntry("tarjetaOnvo", false);
        assertThat(new CheckoutConfigPublicoController(politica, guard, false, false, true).config(new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest())).getBody()).containsEntry("tarjetaOnvo", true);
        com.hotclick.service.OnvoService onvo = mock(com.hotclick.service.OnvoService.class);
        org.mockito.Mockito.when(onvo.isPagosDisponibles()).thenReturn(false);
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<com.hotclick.service.OnvoService> prov = mock(org.springframework.beans.factory.ObjectProvider.class);
        org.mockito.Mockito.when(prov.getIfAvailable()).thenReturn(onvo);
        assertThat(new CheckoutConfigPublicoController(politica, guard, false, false, true, prov).config(new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest())).getBody()).containsEntry("tarjetaOnvo", false);
        org.mockito.Mockito.when(onvo.isPagosDisponibles()).thenReturn(true);
        assertThat(new CheckoutConfigPublicoController(politica, guard, false, false, false, prov).config(new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest())).getBody()).containsEntry("tarjetaOnvo", false);
        assertThat(new CheckoutConfigPublicoController(politica, guard, false, false, true, prov).config(new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest())).getBody()).containsEntry("tarjetaOnvo", true);
    }

    @Test
    void sinpeManualSinDestinoOnvoQuedaApagado() {
        ContraEntregaPolitica politica = mock(ContraEntregaPolitica.class);
        GuestCheckoutGuard guard = mock(GuestCheckoutGuard.class);
        var body = new CheckoutConfigPublicoController(politica, guard, false, true).config(new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest())).getBody();
        assertThat(body).containsEntry("sinpeManual", false).containsEntry("sinpeDestino", "");
    }

    /**
     * INFORME_SINPE (ensayo 1-dic-2026): con ONVO y destino configurados pero sin plazo interno
     * (SINPE_ONVO_TIMEOUT_MINUTOS), /api/sinpe/* rechaza el pago. La config pública no debe anunciar ese SINPE:
     * publica destinoDisponible() y no onvo.sinpeDestino().
     */
    @Test
    void sinpeDestinoSaleDeDestinoDisponibleNoDelDestinoCrudo() {
        ContraEntregaPolitica politica = mock(ContraEntregaPolitica.class);
        GuestCheckoutGuard guard = mock(GuestCheckoutGuard.class);
        com.hotclick.service.OnvoService onvo = mock(com.hotclick.service.OnvoService.class);
        when(onvo.isPagosDisponibles()).thenReturn(true);
        when(onvo.sinpeDestino()).thenReturn("DESTINO_ONVO_PRUEBA");
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<com.hotclick.service.OnvoService> provOnvo =
            mock(org.springframework.beans.factory.ObjectProvider.class);
        when(provOnvo.getIfAvailable()).thenReturn(onvo);
        com.hotclick.service.sinpe.SinpeOnvoMarketplaceService sinpe =
            mock(com.hotclick.service.sinpe.SinpeOnvoMarketplaceService.class);
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<com.hotclick.service.sinpe.SinpeOnvoMarketplaceService> provSinpe =
            mock(org.springframework.beans.factory.ObjectProvider.class);
        when(provSinpe.getIfAvailable()).thenReturn(sinpe);

        var controller = new CheckoutConfigPublicoController(politica, guard, false, true, true, provOnvo, provSinpe);

        // No disponible (sin plazo interno, simulado, etc.): ni destino ni sinpeManual, aunque el destino crudo exista.
        when(sinpe.destinoDisponible()).thenReturn("");
        assertThat(controller.config(new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest())).getBody())
            .containsEntry("sinpeDestino", "").containsEntry("sinpeManual", false);

        // Disponible: se publica. Se evalúa en cada request, no al arrancar.
        when(sinpe.destinoDisponible()).thenReturn(" DESTINO_ONVO_PRUEBA ");
        assertThat(controller.config(new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest())).getBody())
            .containsEntry("sinpeDestino", "DESTINO_ONVO_PRUEBA").containsEntry("sinpeManual", true);
    }

    @Test
    void sinServicioSinpeOnvoElDestinoQuedaVacio() {
        ContraEntregaPolitica politica = mock(ContraEntregaPolitica.class);
        GuestCheckoutGuard guard = mock(GuestCheckoutGuard.class);
        com.hotclick.service.OnvoService onvo = mock(com.hotclick.service.OnvoService.class);
        when(onvo.isPagosDisponibles()).thenReturn(true);
        when(onvo.sinpeDestino()).thenReturn("DESTINO_ONVO_PRUEBA");
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<com.hotclick.service.OnvoService> provOnvo =
            mock(org.springframework.beans.factory.ObjectProvider.class);
        when(provOnvo.getIfAvailable()).thenReturn(onvo);

        var body = new CheckoutConfigPublicoController(politica, guard, false, true, true, provOnvo).config(new org.springframework.web.context.request.ServletWebRequest(new org.springframework.mock.web.MockHttpServletRequest())).getBody();
        assertThat(body).containsEntry("sinpeDestino", "").containsEntry("sinpeManual", false);
    }
}
