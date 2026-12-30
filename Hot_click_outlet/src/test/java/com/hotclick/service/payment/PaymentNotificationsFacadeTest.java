package com.hotclick.service.payment;

import com.hotclick.model.Empresa;
import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.service.AggregatorService;
import com.hotclick.service.NotificacionEmailService;
import com.hotclick.service.VentaAvisoService;
import com.hotclick.service.WebhookDispatcherService;
import com.hotclick.service.analytics.PostHogCaptureService;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("PaymentNotificationsFacade — PostHog pedido_pagado")
class PaymentNotificationsFacadeTest {

    @Mock NotificacionEmailService notificacionEmailService;
    @Mock VentaAvisoService ventaAvisoService;
    @Mock WebhookDispatcherService webhookDispatcher;
    @Mock AggregatorService aggregatorService;
    @Mock PostHogCaptureService postHogCaptureService;

    @InjectMocks PaymentNotificationsFacade facade;

    @Test
    @DisplayName("pedido confirmado captura pedido_pagado y avisa venta")
    void confirmadoCapturaPostHog() {
        Pedido pedido = pedidoPagado();
        Pago pago = pagoStripe();

        facade.onPedidoConfirmado(pedido, pago);

        verify(postHogCaptureService).capturarPedidoPagado(pedido, pago);
        verify(ventaAvisoService).avisarVentaConfirmada(pedido);
    }

    @Test
    @DisplayName("pago fallido no captura pedido_pagado")
    void fallidoNoCapturaPostHog() {
        Pedido pedido = pedidoPagado();

        facade.onPagoFallido(pedido, "tarjeta rechazada");

        verify(postHogCaptureService, never()).capturarPedidoPagado(any(), any());
        verify(notificacionEmailService).enviarPagoFallido(pedido, "tarjeta rechazada");
        verify(ventaAvisoService, never()).avisarVentaConfirmada(any());
    }

    @Test
    @DisplayName("G14: cancelar el propio pedido manda «pedido cancelado» y no el de pago fallido")
    void canceladoPorCompradorNoEsPagoFallido() {
        Pedido pedido = pedidoPagado();

        facade.onPedidoCanceladoPorComprador(pedido);

        verify(notificacionEmailService).enviarPedidoCanceladoPorComprador(pedido);
        verify(notificacionEmailService, never()).enviarPagoFallido(any(), any());
        verify(postHogCaptureService, never()).capturarPedidoPagado(any(), any());
    }

    @Test
    @DisplayName("PostHog ausente no lanza al confirmar")
    void postHogNullNoNpe() {
        ReflectionTestUtils.setField(facade, "postHogCaptureService", null);
        Pedido pedido = pedidoPagado();

        facade.onPedidoConfirmado(pedido, pagoStripe());

        verify(ventaAvisoService, times(1)).avisarVentaConfirmada(pedido);
    }

    private static Pedido pedidoPagado() {
        Empresa empresa = new Empresa();
        empresa.setId(7L);
        Pedido p = new Pedido();
        p.setNumeroPedido("ORD-PH-1");
        p.setTotalPedido(12000);
        p.setMetodoEnvio("DOMICILIO");
        p.setEmpresa(empresa);
        return p;
    }

    private static Pago pagoStripe() {
        Pago pago = new Pago();
        pago.setProveedor("STRIPE");
        return pago;
    }
}
