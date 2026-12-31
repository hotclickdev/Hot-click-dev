package com.hotclick.service.sinpe;

import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.WebhookEvent;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.WebhookEventRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.PaymentService;
import com.hotclick.service.payment.PaymentFailureHandler;
import com.hotclick.service.payment.PedidoGrupoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.hotclick.service.sinpe.SinpeOnvoMarketplaceService.Resultado.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** P-01: garantías del SINPE marketplace por ONVO. */
class SinpeOnvoMarketplaceServiceTest {

    PagoRepository pagoRepo = mock(PagoRepository.class);
    WebhookEventRepository eventos = mock(WebhookEventRepository.class);
    PedidoGrupoService grupo = mock(PedidoGrupoService.class);
    PaymentFailureHandler fallos = mock(PaymentFailureHandler.class);
    PaymentService paymentService = mock(PaymentService.class);
    OnvoService onvo = mock(OnvoService.class);
    com.hotclick.service.payment.AvisoReembolsoPendienteService aviso = mock(com.hotclick.service.payment.AvisoReembolsoPendienteService.class);
    SinpeOnvoMarketplaceService s = new SinpeOnvoMarketplaceService();
    Pago pago;
    Pedido pedido;

    static final String TIPO = "payment-intent.succeeded";

    @BeforeEach
    void armar() {
        ReflectionTestUtils.setField(s, "pagoRepository", pagoRepo);
        ReflectionTestUtils.setField(s, "webhookEventRepository", eventos);
        ReflectionTestUtils.setField(s, "pedidoGrupoService", grupo);
        ReflectionTestUtils.setField(s, "paymentFailureHandler", fallos);
        ReflectionTestUtils.setField(s, "paymentService", paymentService);
        @SuppressWarnings("unchecked")
        org.springframework.beans.factory.ObjectProvider<com.hotclick.service.payment.AvisoReembolsoPendienteService> prov =
            org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        when(prov.getIfAvailable()).thenReturn(aviso);
        ReflectionTestUtils.setField(s, "avisoReembolsoProvider", prov);
        s.setOnvoServiceParaTest(onvo);
        s.setTimeoutMinutosParaTest("15");
        s.setClock(Clock.fixed(Instant.parse("2026-10-25T18:00:00Z"), Constants.ZONA_CR));
        when(onvo.isPagosDisponibles()).thenReturn(true);
        when(onvo.isMockMode()).thenReturn(false);
        when(onvo.modoEsperado()).thenReturn("live");
        when(onvo.sinpeDestino()).thenReturn("0000-0006");
        when(eventos.save(any())).thenAnswer(i -> i.getArgument(0));
        pedido = new Pedido();
        pedido.setNumeroPedido("HC-1");
        pedido.setEstadoPedido(Constants.PEDIDO_PENDIENTE);
        when(grupo.delGrupo(pedido)).thenReturn(List.of(pedido));
        pago = new Pago();
        pago.setId(7L);
        pago.setMonto(12500);
        pago.setProveedor(Constants.PROVEEDOR_SINPE);
        pago.setEstadoPago(Constants.PAGO_PENDIENTE);
        pago.setMerchantToken("ONVOPI:pi_1");
        pago.setPedido(pedido);
        when(pagoRepo.findByMerchantTokenForUpdate("ONVOPI:pi_1")).thenReturn(Optional.of(pago));
        // CONC-02: la lectura previa (sin lock) devuelve el mismo pago; el lock solo se toma si ONVO dice pagado.
        when(pagoRepo.findByMerchantToken("ONVOPI:pi_1")).thenReturn(Optional.of(pago));
    }

    private void get(String status, long amount) {
        doReturn(Map.<String, Object>of("id", "pi_1", "status", status, "amount", amount, "currency", "CRC", "mode", "live")).when(onvo).obtenerPaymentIntent("pi_1");
    }

    @Test
    @DisplayName("succeeded + GET con monto exacto en céntimos: CAPTURADO y confirma pedido; resuelve por ONVOPI:<id>")
    void succeededConfirma() {
        get("succeeded", 1_250_000L);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(CONFIRMADO);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_CAPTURADO);
        verify(paymentService).confirmarPedido(pago);
        verify(pagoRepo).findByMerchantTokenForUpdate("ONVOPI:pi_1");
        verify(eventos, atLeastOnce()).save(argThat((WebhookEvent e) -> TIPO.equals(e.getEventoTipo())
            && "ONVOPI:pi_1".equals(e.getMerchantToken())));
    }

    @Test
    @DisplayName("P-04: llave de prueba (mode=test) marca es_prueba en todos los pedidos del grupo antes de confirmar")
    void llaveDePruebaMarcaGrupo() {
        Pedido otro = new Pedido();
        otro.setEstadoPedido(Constants.PEDIDO_PENDIENTE);
        when(grupo.delGrupo(pedido)).thenReturn(List.of(pedido, otro));
        when(onvo.modoEsperado()).thenReturn("test");
        doReturn(Map.<String, Object>of("id", "pi_1", "status", "succeeded", "amount", 1_250_000L, "currency", "CRC", "mode", "test")).when(onvo).obtenerPaymentIntent("pi_1");
        org.mockito.Mockito.doAnswer(i -> {
            assertThat(pedido.isEsPrueba()).isTrue();
            return null;
        }).when(paymentService).confirmarPedido(pago);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(CONFIRMADO);
        assertThat(pedido.isEsPrueba()).isTrue();
        assertThat(otro.isEsPrueba()).isTrue();
        verify(grupo, org.mockito.Mockito.times(1)).delGrupo(pedido);
    }

    @Test
    @DisplayName("P-04: llave live no marca es_prueba")
    void llaveLiveNoMarca() {
        get("succeeded", 1_250_000L);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(CONFIRMADO);
        assertThat(pedido.isEsPrueba()).isFalse();
    }

    @Test
    @DisplayName("Duplicado (tipo + data.id ya registrado): 2xx sin GET ni confirmar")
    void duplicado() {
        when(eventos.existsByMerchantTokenAndEventoTipo("ONVOPI:pi_1", TIPO)).thenReturn(true);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(DUPLICADO);
        verify(onvo, never()).obtenerPaymentIntent(any());
        verify(paymentService, never()).confirmarPedido(any());
    }

    @Test
    @DisplayName("deferred/processing en el GET = esperar: el pago sigue PENDIENTE")
    void deferredEspera() {
        for (String st : new String[]{"deferred", "processing"}) {
            get(st, 1_250_000L);
            assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(EN_ESPERA);
        }
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_PENDIENTE);
        verify(paymentService, never()).confirmarPedido(any());
    }

    @Test
    @DisplayName("Monto distinto (no exacto) o el body dice succeeded pero el GET no: no confirma")
    void montoDistinto() {
        get("succeeded", 1_249_900L);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(NO_VERIFICADO);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_PENDIENTE);
    }

    @Test
    @DisplayName("GET caído: 5xx transitorio (NO_CONSULTABLE), nada cambia")
    void getCaido() {
        when(onvo.obtenerPaymentIntent("pi_1")).thenThrow(new RuntimeException("timeout"));
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(NO_CONSULTABLE);
    }

    @Test
    @DisplayName("Mock ONVO: fail-closed, nunca confirma")
    void mockNoConfirma() {
        when(onvo.isMockMode()).thenReturn(true);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(NO_CONSULTABLE);
        assertThat(s.destinoDisponible()).isEmpty();
    }

    @Test
    @DisplayName("succeeded después de vencido (FALLIDO): reembolso pendiente, no resucita el pedido")
    void succeededSobreFallido() {
        pago.setEstadoPago(Constants.PAGO_FALLIDO);
        get("succeeded", 1_250_000L);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(COBRADO_SOBRE_CANCELADO);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSO_PENDIENTE);
        verify(paymentService, never()).confirmarPedido(any());
    }

    @Test
    @DisplayName("M-08: succeeded sin stock → COBRADO_SOBREVENTA, el evento queda registrado (sin excepción ni reintento)")
    void succeededSinStock() {
        get("succeeded", 1_250_000L);
        when(paymentService.confirmarPedido(pago)).thenReturn(
            com.hotclick.service.payment.PaymentOrderConfirmationService.Resultado.SOBREVENTA);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(
            com.hotclick.service.sinpe.SinpeOnvoMarketplaceService.Resultado.COBRADO_SOBREVENTA);
        verify(eventos).save(any());
    }

    @Test
    @DisplayName("Ya CAPTURADO: un evento posterior no revierte")
    void capturadoNoRevierte() {
        pago.setEstadoPago(Constants.PAGO_CAPTURADO);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(DUPLICADO);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_CAPTURADO);
    }

    @Test
    @DisplayName("Aviso succeeded tardío sobre pago ya REEMBOLSADO: DUPLICADO sin cambiar estado ni registrar evento")
    void reembolsadoNoSeToca() {
        pago.setEstadoPago(Constants.PAGO_REEMBOLSADO);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(DUPLICADO);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSADO);
        verify(eventos, never()).save(any());
        verify(paymentService, never()).confirmarPedido(any());
        verify(aviso, never()).registrarPendiente(any());
    }

    @Test
    @DisplayName("Carrera: el pago pasa a REEMBOLSADO antes de capturar: DUPLICADO sin cambiar estado ni registrar evento")
    void reembolsadoAntesDeCapturarNoSeToca() {
        Pago reembolsado = new Pago();
        reembolsado.setId(7L);
        reembolsado.setMonto(12500);
        reembolsado.setProveedor(Constants.PROVEEDOR_SINPE);
        reembolsado.setEstadoPago(Constants.PAGO_REEMBOLSADO);
        reembolsado.setMerchantToken("ONVOPI:pi_1");
        reembolsado.setPedido(pedido);
        // La lectura previa sigue PENDIENTE; la relectura bajo el lock ya ve REEMBOLSADO.
        when(pagoRepo.findByMerchantToken("ONVOPI:pi_1")).thenReturn(Optional.of(pago));
        when(pagoRepo.findByMerchantTokenForUpdate("ONVOPI:pi_1")).thenReturn(Optional.of(reembolsado));
        get("succeeded", 1_250_000L);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(DUPLICADO);
        assertThat(reembolsado.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSADO);
        verify(eventos, never()).save(any());
        verify(paymentService, never()).confirmarPedido(any());
        verify(aviso, never()).registrarPendiente(any());
    }

    @Test
    @DisplayName("Plazo interno vencido: cancel + GET canceled libera; GET no canceled no libera; succeeded no cancela")
    void barrido() {
        get("processing", 1_250_000L);
        doReturn(Map.<String, Object>of("id", "pi_1", "status", "processing"), Map.<String, Object>of("id", "pi_1", "status", "processing")).when(onvo).obtenerPaymentIntent("pi_1");
        assertThat(s.cancelarVencido(pago)).isFalse();
        verify(onvo).cancelarPaymentIntent("pi_1");
        verify(fallos, never()).marcarFallido(any(), any());

        doReturn(Map.<String, Object>of("id", "pi_1", "status", "processing"), Map.<String, Object>of("id", "pi_1", "status", "canceled")).when(onvo).obtenerPaymentIntent("pi_1");
        assertThat(s.cancelarVencido(pago)).isTrue();
        verify(fallos).marcarFallido(eq(pago), any());

        reset(fallos);
        clearInvocations(onvo);
        doReturn(Map.<String, Object>of("id", "pi_1", "status", "succeeded")).when(onvo).obtenerPaymentIntent("pi_1");
        assertThat(s.cancelarVencido(pago)).isFalse();
        verify(onvo, never()).cancelarPaymentIntent(any());
        verify(fallos, never()).marcarFallido(any(), any());
    }

    @Test
    @DisplayName("iniciar: identificación con guiones mín. 12; monto exacto; ONVOPI y plazo interno guardados antes de confirmar")
    void iniciar() {
        assertThatThrownBy(() -> s.iniciar(pago, "112345678", 0, "00000001")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> s.iniciar(pago, "01-1234-5678", 0, "abc")).isInstanceOf(IllegalArgumentException.class);
        when(onvo.crearPaymentIntent(eq(12500), any(), any())).thenReturn(new OnvoService.OnvoPaymentIntent("pi_9"));
        when(onvo.crearMetodoPagoSinpePos("01-1234-5678", 0, "00000001", null)).thenReturn(new OnvoService.OnvoPaymentMethod("pm_1"));
        LocalDateTime plazo = s.iniciar(pago, "01-1234-5678", 0, "00000001");
        assertThat(pago.getMerchantToken()).isEqualTo("ONVOPI:pi_9");
        assertThat(pago.getPlazoInternoSinpe()).isEqualTo(plazo)
            .isEqualTo(LocalDateTime.of(2026, 10, 25, 12, 15));
        // SCALE1: el Pago gestionado se escribe por dirty checking dentro del checkout, sin save().
        verify(pagoRepo, never()).save(any());
        verify(onvo).confirmarPaymentIntent("pi_9", "pm_1");
    }

    @Test
    @DisplayName("SCALE1: webhook confirmado = 0 save() del Pago y 1 solo INSERT del evento ya cerrado")
    void scale1_sinSavesRedundantes() throws Exception {
        get("succeeded", 1_250_000L);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(CONFIRMADO);
        verify(pagoRepo, never()).save(any());
        verify(eventos, org.mockito.Mockito.times(1)).save(argThat((WebhookEvent e) -> Boolean.TRUE.equals(e.getProcesado())));
        var tx = SinpeOnvoMarketplaceService.class.getMethod("iniciar", com.hotclick.model.Pago.class, String.class, Integer.class, String.class)
            .getAnnotation(org.springframework.transaction.annotation.Transactional.class);
        assertThat(tx.propagation()).isEqualTo(org.springframework.transaction.annotation.Propagation.MANDATORY);
    }

    @Test
    @DisplayName("Fail-closed: sin plazo interno configurado no hay SINPE")
    void sinPlazo() {
        s.setTimeoutMinutosParaTest("");
        assertThat(s.destinoDisponible()).isEmpty();
        assertThatThrownBy(() -> s.iniciar(pago, "01-1234-5678", 0, "00000001")).isInstanceOf(IllegalStateException.class);
        verify(onvo, never()).crearPaymentIntent(anyInt(), any(), any());
    }

    @Test
    @DisplayName("Aviso al admin IT: SINPE vía ONVO sobre pedido cancelado registra el aviso (marca en la transacción) una vez")
    void sinpeSobreCanceladoRegistraAviso() {
        pago.setEstadoPago(Constants.PAGO_FALLIDO);
        get("succeeded", 1_250_000L);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(COBRADO_SOBRE_CANCELADO);
        verify(aviso, times(1)).registrarPendiente(pago);
        // El reintento del webhook es DUPLICADO: no vuelve a registrar.
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(DUPLICADO);
        verify(aviso, times(1)).registrarPendiente(any());
    }

    @Test
    @DisplayName("Aviso al admin IT: un cobro SINPE confirmado no registra aviso de reembolso")
    void sinpeConfirmadoNoAvisa() {
        get("succeeded", 1_250_000L);
        when(paymentService.confirmarPedido(pago)).thenReturn(
            com.hotclick.service.payment.PaymentOrderConfirmationService.Resultado.CONFIRMADO);
        s.confirmarPorWebhook(TIPO, "pi_1");
        verify(aviso, never()).registrarPendiente(any());
    }

    // ---- N-01 / N-02 (pagos-checkout-b862c6e2) ----

    @Test
    @DisplayName("N-01: cancelar del comprador: POST cancel + GET canceled → CANCELADO; sin confirmar → NO_CONFIRMADO")
    void compradorCancelaIntent() {
        doReturn(Map.<String, Object>of("id", "pi_1", "status", "requires_action"),
            Map.<String, Object>of("id", "pi_1", "status", "canceled")).when(onvo).obtenerPaymentIntent("pi_1");
        assertThat(s.cerrarIntentParaComprador(pago)).isEqualTo(SinpeOnvoMarketplaceService.CierreComprador.CANCELADO);
        verify(onvo).cancelarPaymentIntent("pi_1");

        clearInvocations(onvo);
        doReturn(Map.<String, Object>of("id", "pi_1", "status", "processing")).when(onvo).obtenerPaymentIntent("pi_1");
        assertThat(s.cerrarIntentParaComprador(pago)).isEqualTo(SinpeOnvoMarketplaceService.CierreComprador.NO_CONFIRMADO);

        doThrow(new RuntimeException("timeout")).when(onvo).obtenerPaymentIntent("pi_1");
        assertThat(s.cerrarIntentParaComprador(pago)).isEqualTo(SinpeOnvoMarketplaceService.CierreComprador.NO_CONFIRMADO);
        verify(fallos, never()).marcarFallido(any(), any());
    }

    @Test
    @DisplayName("N-01: ya succeeded en ONVO → PAGADO y no se cancela el intent; mock → SIMULADO; sin llave → NO_CONFIRMADO")
    void compradorPagadoMockSinLlave() {
        get("succeeded", 1_250_000L);
        assertThat(s.cerrarIntentParaComprador(pago)).isEqualTo(SinpeOnvoMarketplaceService.CierreComprador.PAGADO);
        verify(onvo, never()).cancelarPaymentIntent(any());

        when(onvo.isMockMode()).thenReturn(true);
        assertThat(s.cerrarIntentParaComprador(pago)).isEqualTo(SinpeOnvoMarketplaceService.CierreComprador.SIMULADO);

        when(onvo.isMockMode()).thenReturn(false);
        when(onvo.isPagosDisponibles()).thenReturn(false);
        assertThat(s.cerrarIntentParaComprador(pago)).isEqualTo(SinpeOnvoMarketplaceService.CierreComprador.NO_CONFIRMADO);
        verify(onvo, never()).cancelarPaymentIntent(any());
    }

    @Test
    @DisplayName("N-02: plazo vencido y ONVO dice succeeded (webhook perdido) → se confirma con la función del webhook")
    void vencidoSucceededConfirmaPorRespaldo() {
        get("succeeded", 1_250_000L);
        assertThat(s.cancelarVencido(pago)).isFalse();
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_CAPTURADO);
        verify(paymentService).confirmarPedido(pago);
        verify(onvo, never()).cancelarPaymentIntent(any());
        verify(fallos, never()).marcarFallido(any(), any());
        // El webhook tardío sale DUPLICADO (idempotente).
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(DUPLICADO);
    }

    @Test
    @DisplayName("N-01: barrido de cerrados: cobrado sobre cancelado → REEMBOLSO_PENDIENTE sin revivir; abierto → cancel en ONVO")
    void revisarCerradoCobradoYAbierto() {
        pedido.setEstadoPedido(Constants.PEDIDO_CANCELADO);
        pago.setEstadoPago(Constants.PAGO_FALLIDO);
        get("succeeded", 1_250_000L);
        assertThat(s.revisarCerrado(pago)).isEqualTo(COBRADO_SOBRE_CANCELADO);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSO_PENDIENTE);
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_CANCELADO);
        verify(paymentService, never()).confirmarPedido(any());
        verify(aviso).registrarPendiente(pago);

        Pago otro = new Pago();
        otro.setId(8L);
        otro.setMonto(12500);
        otro.setProveedor(Constants.PROVEEDOR_SINPE);
        otro.setEstadoPago(Constants.PAGO_FALLIDO);
        otro.setMerchantToken("ONVOPI:pi_2");
        otro.setPedido(pedido);
        when(pagoRepo.findByMerchantTokenForUpdate("ONVOPI:pi_2")).thenReturn(Optional.of(otro));
        when(pagoRepo.findByMerchantToken("ONVOPI:pi_2")).thenReturn(Optional.of(otro));
        doReturn(Map.<String, Object>of("id", "pi_2", "status", "requires_action", "amount", 1_250_000L, "currency", "CRC", "mode", "live"))
            .when(onvo).obtenerPaymentIntent("pi_2");
        assertThat(s.revisarCerrado(otro)).isEqualTo(EN_ESPERA);
        verify(onvo).cancelarPaymentIntent("pi_2");
        assertThat(otro.getEstadoPago()).isEqualTo(Constants.PAGO_FALLIDO);
    }

    @Test
    @DisplayName("N-01: el reclamo de cerrados rota (marca fechaActualizacion) y la consulta ordena el más viejo primero")
    void reclamoRota() throws Exception {
        Pago a = new Pago();
        when(pagoRepo.reclamarSinpeOnvoCerrados(eq(Constants.PROVEEDOR_SINPE), eq("ONVOPI:"), any(), any()))
            .thenReturn(List.of(a));
        assertThat(s.reclamarCerradosRecientes()).containsExactly(a);
        assertThat(a.getFechaActualizacion()).isNotNull();
        String jpql = PagoRepository.class.getMethod("reclamarSinpeOnvoCerrados", String.class, String.class,
                LocalDateTime.class, org.springframework.data.domain.Pageable.class)
            .getAnnotation(org.springframework.data.jpa.repository.Query.class).value();
        assertThat(jpql).contains("'FALLIDO', 'CANCELADO'").contains("CONCAT(:prefijo, '%')")
            .contains("ORDER BY p.fechaActualizacion ASC NULLS FIRST");
    }

    // ---- CONC-02: el GET a ONVO ya no se hace con el Pago bloqueado ----

    @Test
    @DisplayName("CONC-02: el GET a ONVO corre ANTES de tomar el lock del pago (lectura sin lock → GET → FOR UPDATE)")
    void getSeHaceSinElLockDelPago() {
        doAnswer(i -> {
            // En este instante (red hacia ONVO) el pago NO debe estar bloqueado.
            verify(pagoRepo, never()).findByMerchantTokenForUpdate(any());
            return Map.<String, Object>of("id", "pi_1", "status", "succeeded", "amount", 1_250_000L, "currency", "CRC", "mode", "live");
        }).when(onvo).obtenerPaymentIntent("pi_1");

        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(CONFIRMADO);

        InOrder orden = inOrder(pagoRepo, onvo);
        orden.verify(pagoRepo).findByMerchantToken("ONVOPI:pi_1");
        orden.verify(onvo).obtenerPaymentIntent("pi_1");
        orden.verify(pagoRepo).findByMerchantTokenForUpdate("ONVOPI:pi_1");
    }

    @Test
    @DisplayName("CONC-02: si ONVO dice en espera / no verificado / no responde, nunca se toma el lock del pago")
    void sinPagoNoHayLock() {
        get("processing", 1_250_000L);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(EN_ESPERA);
        get("succeeded", 1_249_900L);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(NO_VERIFICADO);
        when(onvo.obtenerPaymentIntent("pi_1")).thenThrow(new RuntimeException("timeout"));
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(NO_CONSULTABLE);
        verify(pagoRepo, never()).findByMerchantTokenForUpdate(any());
        verify(paymentService, never()).confirmarPedido(any());
    }

    @Test
    @DisplayName("CONC-02: pago inexistente, de otro proveedor o ya cerrado: responde sin GET y sin lock")
    void descartesSinGetNiLock() {
        when(pagoRepo.findByMerchantToken("ONVOPI:pi_x")).thenReturn(Optional.empty());
        assertThat(s.confirmarPorWebhook(TIPO, "pi_x")).isEqualTo(NO_ENCONTRADO);

        Pago tarjeta = new Pago();
        tarjeta.setProveedor(Constants.PROVEEDOR_ONVO);
        when(pagoRepo.findByMerchantToken("ONVOPI:pi_t")).thenReturn(Optional.of(tarjeta));
        assertThat(s.confirmarPorWebhook(TIPO, "pi_t")).isEqualTo(NO_ENCONTRADO);

        pago.setEstadoPago(Constants.PAGO_CAPTURADO);
        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(DUPLICADO);

        verify(onvo, never()).obtenerPaymentIntent(any());
        verify(pagoRepo, never()).findByMerchantTokenForUpdate(any());
    }

    @Test
    @DisplayName("CONC-02: otro proceso captura mientras se consulta a ONVO → bajo el lock se revalida y sale DUPLICADO (una sola captura)")
    void revalidaBajoElLockPagoYaCapturado() {
        Pago yaCapturado = new Pago();
        yaCapturado.setId(7L);
        yaCapturado.setMonto(12500);
        yaCapturado.setProveedor(Constants.PROVEEDOR_SINPE);
        yaCapturado.setEstadoPago(Constants.PAGO_CAPTURADO);
        yaCapturado.setMerchantToken("ONVOPI:pi_1");
        yaCapturado.setPedido(pedido);
        when(pagoRepo.findByMerchantTokenForUpdate("ONVOPI:pi_1")).thenReturn(Optional.of(yaCapturado));
        get("succeeded", 1_250_000L);

        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(DUPLICADO);

        verify(paymentService, never()).confirmarPedido(any());
        verify(eventos, never()).save(any());
    }

    @Test
    @DisplayName("CONC-02: el evento se registra mientras se consulta a ONVO → bajo el lock se revalida y sale DUPLICADO")
    void revalidaBajoElLockEventoYaRegistrado() {
        when(eventos.existsByMerchantTokenAndEventoTipo("ONVOPI:pi_1", TIPO)).thenReturn(false, true);
        get("succeeded", 1_250_000L);

        assertThat(s.confirmarPorWebhook(TIPO, "pi_1")).isEqualTo(DUPLICADO);

        verify(paymentService, never()).confirmarPedido(any());
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_PENDIENTE);
    }

    @Test
    @DisplayName("CONC-02: confirmarPorWebhook no abre transacción (el GET va fuera); capturarConsultado sí")
    void soloLaCapturaEsTransaccional() throws Exception {
        assertThat(SinpeOnvoMarketplaceService.class.getMethod("confirmarPorWebhook", String.class, String.class)
            .getAnnotation(org.springframework.transaction.annotation.Transactional.class)).isNull();
        assertThat(SinpeOnvoMarketplaceService.class.getMethod("capturarConsultado", String.class, String.class, Map.class)
            .getAnnotation(org.springframework.transaction.annotation.Transactional.class)).isNotNull();
    }
}
