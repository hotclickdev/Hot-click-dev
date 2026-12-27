package com.hotclick.controller;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.model.Pago;
import com.hotclick.monitoreo.CobroHuerfanoAlerta;
import com.hotclick.payment.OnvoPaymentProvider;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.WebhookEventRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.pos.PosQrVentaService;
import com.hotclick.service.suscripcion.OnvoBillingWebhookHandler;
import com.hotclick.utils.Constants;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;

/**
 * Cobro sin registro, de punta a punta en memoria: controlador real + proveedor real + alerta real (solo se simulan
 * ONVO, los repositorios y el POS). El webhook sigue respondiendo 200 «ok» (ONVO no debe reintentar en bucle).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Webhook ONVO payment-intent.succeeded | intent sin Pago: alerta, contador y mismo 200")
class OnvoWebhookIntentSinRegistroTest {

    private static final String CLAVE_WEBHOOK_PRUEBA = "webhook_secret_prueba";
    private static final String INTENT = "cmgxy1234567890abcdefQRST";
    private static final String CUERPO =
        "{\"type\":\"payment-intent.succeeded\",\"data\":{\"id\":\"" + INTENT + "\"}}";

    @Mock OnvoService onvoService;
    @Mock PagoRepository pagoRepository;
    @Mock WebhookEventRepository webhookEventRepository;
    @Mock PosQrVentaService posQrVentaService;
    @Mock OnvoBillingWebhookHandler billingWebhookHandler;

    private MeterRegistry registry;
    private OnvoWebhookController controller;
    private ListAppender<ILoggingEvent> logs;
    private Logger logger;

    @BeforeEach
    void armar() {
        registry = new SimpleMeterRegistry();
        OnvoPaymentProvider provider = new OnvoPaymentProvider();
        ReflectionTestUtils.setField(provider, "onvoService", onvoService);
        ReflectionTestUtils.setField(provider, "pagoRepository", pagoRepository);
        ReflectionTestUtils.setField(provider, "webhookEventRepository", webhookEventRepository);
        ReflectionTestUtils.setField(provider, "cobroHuerfanoAlerta", new CobroHuerfanoAlerta(registry));
        controller = new OnvoWebhookController(onvoService, provider, posQrVentaService, billingWebhookHandler, new ObjectMapper());

        when(onvoService.getWebhookSecret()).thenReturn(CLAVE_WEBHOOK_PRUEBA);
        when(onvoService.isPagosDisponibles()).thenReturn(true);
        when(billingWebhookHandler.manejarSiBilling(any(), any(), any())).thenReturn(false);
        when(posQrVentaService.confirmarSinpeOnvoPorWebhook(any(), any())).thenReturn(false);
        when(pagoRepository.findFirstByOnvoPaymentIntentId(any())).thenReturn(Optional.empty());
        when(pagoRepository.findTopByPedidoId(any())).thenReturn(Optional.empty());

        logger = (Logger) LoggerFactory.getLogger(CobroHuerfanoAlerta.class);
        logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void cerrar() {
        logger.detachAppender(logs);
    }

    private void onvoDevuelveIntent(String estado, Map<String, String> metadata) {
        doReturn(Map.of("id", INTENT, "status", estado, "amount", 1_250_000, "currency", "CRC", "mode", "live",
            "metadata", metadata)).when(onvoService).obtenerPaymentIntent(INTENT);
    }

    private ResponseEntity<Map<String, String>> webhook() {
        return controller.recibirWebhookOnvo(CUERPO, CLAVE_WEBHOOK_PRUEBA);
    }

    private List<ILoggingEvent> alertas() {
        return logs.list.stream()
            .filter(e -> e.getLevel() == Level.ERROR && e.getFormattedMessage().startsWith("[ALERTA-PAGO]"))
            .toList();
    }

    private double contador() {
        return registry.get(CobroHuerfanoAlerta.METRICA).counter().count();
    }

    @Test
    @DisplayName("Intent cobrado sin ningún Pago (metadata.pedidoId de un pedido revertido): 200 ok, una alerta y contador en 1")
    void intentSinPagoAlerta() {
        onvoDevuelveIntent("succeeded", Map.of("pedidoId", "4821", "numeroPedido", "HC-4821"));

        ResponseEntity<Map<String, String>> r = webhook();

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody()).containsEntry("status", "ok").containsEntry("type", "payment-intent.succeeded");
        assertThat(alertas()).hasSize(1);
        String msg = alertas().get(0).getFormattedMessage();
        assertThat(msg).contains("intent=cmgx...QRST").contains("montoCentimos=1250000").contains("moneda=CRC")
            .contains("pedidoId=4821");
        assertThat(contador()).isEqualTo(1.0);
    }

    private List<ILoggingEvent> advertenciasSinMarca() {
        return logs.list.stream()
            .filter(e -> e.getLevel() == Level.WARN
                && e.getFormattedMessage().contains("Intent sin marca propia y sin Pago"))
            .toList();
    }

    private double contadorSinMarca() {
        return registry.get(CobroHuerfanoAlerta.METRICA_SIN_MARCA).counter().count();
    }

    @Test
    @DisplayName("Intent cobrado sin metadata y sin Pago: sin alerta fuerte, solo WARN y contador aparte; sigue 200 ok")
    void intentSinMetadataSoloAdvierte() {
        onvoDevuelveIntent("succeeded", Map.of());

        ResponseEntity<Map<String, String>> r = webhook();

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody()).containsEntry("status", "ok").containsEntry("type", "payment-intent.succeeded");
        assertThat(alertas()).isEmpty();
        assertThat(advertenciasSinMarca()).hasSize(1);
        assertThat(contadorSinMarca()).isEqualTo(1.0);
        assertThat(contador()).isZero();
    }

    @Test
    @DisplayName("Intent de una suscripción o renovación (metadata empresa_id/plan_id, sin marca de checkout): solo WARN, 200 ok")
    void intentDeSuscripcionSoloAdvierte() {
        onvoDevuelveIntent("succeeded", Map.of("empresa_id", "4", "plan_id", "2"));

        assertThat(webhook().getStatusCode().value()).isEqualTo(200);
        assertThat(alertas()).isEmpty();
        assertThat(advertenciasSinMarca()).hasSize(1);
        assertThat(contadorSinMarca()).isEqualTo(1.0);
        assertThat(contador()).isZero();
    }

    @Test
    @DisplayName("Sin marca propia, el reintento de ONVO no repite el WARN ni suma al contador aparte (y sigue 200 ok)")
    void sinMarcaReintentoUnSoloWarn() {
        onvoDevuelveIntent("succeeded", Map.of());

        assertThat(webhook().getStatusCode().value()).isEqualTo(200);
        assertThat(webhook().getStatusCode().value()).isEqualTo(200);

        assertThat(advertenciasSinMarca()).hasSize(1);
        assertThat(contadorSinMarca()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("SINPE del marketplace sin Pago (checkout revertido: origen y pagoId): alerta fuerte y 200 ok")
    void sinpeMarketplaceSinPagoAlerta() {
        onvoDevuelveIntent("succeeded", Map.of("origen", "marketplace-sinpe", "pagoId", "77"));

        assertThat(webhook().getStatusCode().value()).isEqualTo(200);
        assertThat(alertas()).hasSize(1);
        assertThat(alertas().get(0).getFormattedMessage()).contains("origen=marketplace-sinpe").contains("pagoId=77");
        assertThat(contador()).isEqualTo(1.0);
        assertThat(contadorSinMarca()).isZero();
    }

    @Test
    @DisplayName("El log (alerta fuerte y WARN sin marca) no contiene el id completo del intent")
    void logSinIdCompleto() {
        onvoDevuelveIntent("succeeded", Map.of("pedidoId", "4821"));
        webhook();
        assertThat(logs.list).isNotEmpty();
        for (ILoggingEvent e : logs.list) {
            assertThat(e.getFormattedMessage()).doesNotContain(INTENT);
        }

        logs.list.clear();
        onvoDevuelveIntent("succeeded", Map.of());
        webhook();
        assertThat(advertenciasSinMarca()).hasSize(1);
        for (ILoggingEvent e : logs.list) {
            assertThat(e.getFormattedMessage()).doesNotContain(INTENT);
        }
    }

    @Test
    @DisplayName("Reintento de ONVO del mismo intent: sigue 200 ok y una sola alerta; el contador no se infla")
    void reintentoUnaSolaAlerta() {
        onvoDevuelveIntent("succeeded", Map.of("pedidoId", "4821"));

        assertThat(webhook().getStatusCode().value()).isEqualTo(200);
        assertThat(webhook().getStatusCode().value()).isEqualTo(200);
        assertThat(webhook().getStatusCode().value()).isEqualTo(200);

        assertThat(alertas()).hasSize(1);
        assertThat(contador()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Intent que sí tiene Pago (guardado por la sesión): sin alerta ni contador")
    void intentConPagoNoAlerta() {
        Pago pago = new Pago();
        pago.setMerchantToken("cs_1");
        pago.setProveedor(Constants.PROVEEDOR_ONVO);
        pago.setEstadoPago(Constants.PAGO_CAPTURADO);
        when(pagoRepository.findFirstByOnvoPaymentIntentId(INTENT)).thenReturn(Optional.of(pago));
        onvoDevuelveIntent("succeeded", Map.of("pedidoId", "4821"));

        ResponseEntity<Map<String, String>> r = webhook();

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody()).containsEntry("status", "duplicate");
        assertThat(alertas()).isEmpty();
        assertThat(registry.find(CobroHuerfanoAlerta.METRICA).counter().count()).isZero();
    }

    @Test
    @DisplayName("Intent con Pago hallado por metadata.pedidoId: sin alerta")
    void intentConPagoPorPedidoNoAlerta() {
        Pago pago = new Pago();
        pago.setMerchantToken("cs_1");
        pago.setProveedor(Constants.PROVEEDOR_ONVO);
        pago.setEstadoPago(Constants.PAGO_CAPTURADO);
        when(pagoRepository.findTopByPedidoId(4821L)).thenReturn(Optional.of(pago));
        onvoDevuelveIntent("succeeded", Map.of("pedidoId", "4821"));

        assertThat(webhook().getStatusCode().value()).isEqualTo(200);
        assertThat(alertas()).isEmpty();
        assertThat(registry.find(CobroHuerfanoAlerta.METRICA).counter().count()).isZero();
    }

    @Test
    @DisplayName("Intent de otro flujo propio (POS tarjeta): 200 ok y sin alerta")
    void otroFlujoNoAlerta() {
        onvoDevuelveIntent("succeeded", Map.of("origen", "pos-qr", "posQrSesionId", "5"));

        assertThat(webhook().getStatusCode().value()).isEqualTo(200);
        assertThat(alertas()).isEmpty();
    }

    @Test
    @DisplayName("Si el GET a ONVO no confirma succeeded, o ONVO no tiene el intent, no hay alerta (y sigue 200 ok)")
    void sinConfirmarNoAlerta() {
        onvoDevuelveIntent("processing", Map.of("pedidoId", "4821"));
        assertThat(webhook().getStatusCode().value()).isEqualTo(200);

        doReturn(Map.of()).when(onvoService).obtenerPaymentIntent(INTENT);
        assertThat(webhook().getStatusCode().value()).isEqualTo(200);

        assertThat(alertas()).isEmpty();
        assertThat(advertenciasSinMarca()).isEmpty();
    }

    @Test
    @DisplayName("Sin llave utilizable (NO_CONSULTABLE) sigue siendo 503 y sin alerta: no cambia el contrato del webhook")
    void sinLlaveSigue503() {
        when(onvoService.isPagosDisponibles()).thenReturn(false);

        assertThat(webhook().getStatusCode().value()).isEqualTo(503);
        assertThat(alertas()).isEmpty();
    }

    @Test
    @DisplayName("Si la alerta falla (excepción), el webhook igual responde 200 ok")
    void alertaQueFallaNoRompeElWebhook() {
        CobroHuerfanoAlerta rota = new CobroHuerfanoAlerta(registry) {
            @Override public synchronized boolean registrar(String intentId, Map<?, ?> intent) {
                throw new IllegalStateException("falla simulada");
            }
        };
        OnvoPaymentProvider provider = new OnvoPaymentProvider();
        ReflectionTestUtils.setField(provider, "onvoService", onvoService);
        ReflectionTestUtils.setField(provider, "pagoRepository", pagoRepository);
        ReflectionTestUtils.setField(provider, "webhookEventRepository", webhookEventRepository);
        ReflectionTestUtils.setField(provider, "cobroHuerfanoAlerta", rota);
        controller = new OnvoWebhookController(onvoService, provider, posQrVentaService, billingWebhookHandler, new ObjectMapper());
        onvoDevuelveIntent("succeeded", Map.of("pedidoId", "4821"));

        ResponseEntity<Map<String, String>> r = webhook();

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody()).containsEntry("status", "ok");
    }
}
