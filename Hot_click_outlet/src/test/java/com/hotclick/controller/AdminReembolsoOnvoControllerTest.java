package com.hotclick.controller;

import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.OnvoService.OnvoReembolso;
import com.hotclick.service.reembolso.ReembolsoOnvoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Reembolso del admin por ONVO: éxito, rechazo (queda pendiente), duda (no marca devuelto) y pago por fuera (409). */
class AdminReembolsoOnvoControllerTest {

    private static final String URL = "/api/admin/pedidos/7/reembolso-onvo";
    private static final String SESION = "cs_test_sesion_fake";
    private static final String INTENT = "pi_test_intent_fake";

    private final PedidoRepository pedidoRepository = mock(PedidoRepository.class);
    private final PagoRepository pagoRepository = mock(PagoRepository.class);
    private final OnvoService onvo = mock(OnvoService.class);
    private final PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    private final com.hotclick.service.reembolso.ReembolsoStockService stock = mock(com.hotclick.service.reembolso.ReembolsoStockService.class);
    private MockMvc mvc;
    private Pedido pedido;
    private Pago pago;

    @BeforeEach
    void setUp() {
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        pedido = new Pedido();
        pedido.setId(7L);
        pedido.setNumeroPedido("HC-7");
        pedido.setEstadoPedido(Constants.PEDIDO_PAGADO);
        pago = new Pago();
        pago.setId(70L);
        pago.setProveedor(Constants.PROVEEDOR_ONVO);
        pago.setEstadoPago(Constants.PAGO_CAPTURADO);
        pago.setMonto(15000);
        pago.setMerchantToken(SESION);
        when(pedidoRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.findById(7L)).thenReturn(Optional.of(pedido));
        when(pagoRepository.findTopByPedidoId(7L)).thenReturn(Optional.of(pago));
        when(pagoRepository.findById(70L)).thenReturn(Optional.of(pago));
        when(onvo.reembolsable(anyString())).thenReturn(true);
        doReturn(Map.of("id", SESION, "paymentIntentId", INTENT)).when(onvo).obtenerCheckoutSession(SESION);
        doReturn(java.util.Map.of("id", INTENT, "status", "succeeded", "amount", 1_500_000, "currency", "CRC"))
            .when(onvo).obtenerPaymentIntent(INTENT);
        ReembolsoOnvoService service = new ReembolsoOnvoService(pedidoRepository, pagoRepository, onvo, stock, txManager);
        mvc = MockMvcBuilders.standaloneSetup(new AdminReembolsoOnvoController(service)).build();
    }

    @Test
    void onvoConfirma_pagoReembolsadoYPedidoCancelado() throws Exception {
        when(onvo.crearReembolso(eq(INTENT), anyString(), anyString(), eq(1_500_000L))).thenReturn(new OnvoReembolso("rf_test_1", "succeeded"));

        mvc.perform(post(URL))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.estadoPedido").value(Constants.PEDIDO_CANCELADO))
            .andExpect(jsonPath("$.data.estadoPago").value(Constants.PAGO_REEMBOLSADO));

        assertEquals(15000, pago.getMontoReembolsado());
        assertEquals("rf_test_1", pago.getOnvoReembolsoId());
        verify(onvo, times(1)).crearReembolso(eq(INTENT), anyString(), anyString(), eq(1_500_000L));
    }

    @Test
    void onvoRechaza_quedaPendienteYNoMarcaDevuelto() throws Exception {
        when(onvo.crearReembolso(eq(INTENT), anyString(), anyString(), eq(1_500_000L)))
            .thenThrow(HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "Bad Request", null,
                "{\"statusCode\":400,\"code\":\"refunds.payment_intent_already_payed\",\"message\":\"Payment intent already payed\"}".getBytes(), null));

        mvc.perform(post(URL))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("refunds.payment_intent_already_payed")))
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("REEMBOLSO_PENDIENTE")));

        assertEquals(Constants.PEDIDO_REEMBOLSO_PENDIENTE, pedido.getEstadoPedido());
        assertEquals(Constants.PAGO_REEMBOLSO_PENDIENTE, pago.getEstadoPago());
        assertNull(pago.getMontoReembolsado());
        assertEquals(15000, pago.getMontoReembolsoPendiente());

        mvc.perform(post(URL))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("refunds.payment_intent_already_payed")));
        verify(onvo, times(1)).crearReembolso(anyString(), anyString(), anyString(), anyLong());
        verify(onvo, never()).cancelarPaymentIntent(anyString());
        assertNull(pago.getMontoReembolsado());
    }

    @Test
    void onvoDevuelveFailed_revierte() throws Exception {
        when(onvo.crearReembolso(eq(INTENT), anyString(), anyString(), eq(1_500_000L))).thenReturn(new OnvoReembolso("rf_test_2", "failed"));

        mvc.perform(post(URL)).andExpect(status().isBadGateway());

        assertEquals(Constants.PEDIDO_PAGADO, pedido.getEstadoPedido());
        assertEquals(Constants.PAGO_CAPTURADO, pago.getEstadoPago());
        assertNull(pago.getMontoReembolsado());
    }

    @Test
    void onvoSinRespuesta_quedaPendienteNuncaDevueltoYNoSeRepide() throws Exception {
        when(onvo.crearReembolso(eq(INTENT), anyString(), anyString(), eq(1_500_000L))).thenThrow(new ResourceAccessException("timeout"));

        mvc.perform(post(URL))
            .andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.message").value(ReembolsoOnvoService.MSG_EN_DUDA));
        assertEquals(Constants.PEDIDO_REEMBOLSO_PENDIENTE, pedido.getEstadoPedido());
        assertEquals(Constants.PAGO_REEMBOLSO_PENDIENTE, pago.getEstadoPago());
        assertNull(pago.getMontoReembolsado());

        mvc.perform(post(URL))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString(ReembolsoOnvoService.MSG_REVISAR)));
        verify(onvo, times(1)).crearReembolso(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    void pendingEnOnvo_202YAlReconsultarSeConfirma() throws Exception {
        when(onvo.crearReembolso(eq(INTENT), anyString(), anyString(), eq(1_500_000L))).thenReturn(new OnvoReembolso("rf_test_3", "pending"));
        mvc.perform(post(URL)).andExpect(status().isAccepted());
        assertEquals(Constants.PAGO_REEMBOLSO_PENDIENTE, pago.getEstadoPago());

        when(onvo.obtenerReembolso("rf_test_3")).thenReturn(new OnvoReembolso("rf_test_3", "succeeded"));
        mvc.perform(post(URL)).andExpect(status().isOk());
        assertEquals(Constants.PAGO_REEMBOLSADO, pago.getEstadoPago());
        assertEquals(Constants.PEDIDO_CANCELADO, pedido.getEstadoPedido());
        verify(onvo, times(1)).crearReembolso(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    void pagadoPorFuera_409SinTocarOnvo() throws Exception {
        pago.setProveedor("MANUAL");

        mvc.perform(post(URL))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(ReembolsoOnvoService.MSG_SIN_PAGO_ONVO));
        assertEquals(Constants.PEDIDO_PAGADO, pedido.getEstadoPedido());
        verify(onvo, never()).crearReembolso(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    void soloAdmin() throws Exception {
        PreAuthorize pa = AdminReembolsoOnvoController.class
            .getMethod("reembolsar", Long.class).getAnnotation(PreAuthorize.class);
        assertEquals("hasRole('ADMIN')", pa.value());
    }

    @Test
    void resolucionManual_soloAdmin_yDevueltoSinConfirmar400() throws Exception {
        PreAuthorize pa = AdminReembolsoOnvoController.class.getMethod("resolver", Long.class,
            AdminReembolsoOnvoController.ResolucionRequest.class, org.springframework.security.core.Authentication.class)
            .getAnnotation(PreAuthorize.class);
        assertEquals("hasRole('ADMIN')", pa.value());
        when(onvo.crearReembolso(eq(INTENT), anyString(), anyString(), eq(1_500_000L))).thenThrow(new ResourceAccessException("timeout"));
        mvc.perform(post(URL)).andExpect(status().isBadGateway());

        mvc.perform(post(URL + "/resolucion").contentType("application/json").content("{\"resultado\":\"DEVUELTO\"}"))
            .andExpect(status().isBadRequest());
        assertEquals(Constants.PAGO_REEMBOLSO_PENDIENTE, pago.getEstadoPago());

        mvc.perform(post(URL + "/resolucion").contentType("application/json")
                .content("{\"resultado\":\"DEVUELTO\",\"confirmado\":true}"))
            .andExpect(status().isOk());
        assertEquals(Constants.PAGO_REEMBOLSADO, pago.getEstadoPago());
        assertEquals(Constants.PEDIDO_CANCELADO, pedido.getEstadoPedido());
        verify(onvo, times(1)).crearReembolso(anyString(), anyString(), anyString(), anyLong());
    }

    /** Decisión 2026-12-14 (a): un monto parcial en el cuerpo se ignora; siempre se devuelve el total pagado. */
    @Test
    void montoParcialEnElCuerpo_seIgnoraYSeDevuelveElTotal() throws Exception {
        when(onvo.crearReembolso(eq(INTENT), anyString(), anyString(), eq(1_500_000L))).thenReturn(new OnvoReembolso("rf_test_total", "succeeded"));

        mvc.perform(post(URL).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("{\"monto\":5000,\"amount\":500000}"))
            .andExpect(status().isOk());

        assertEquals(15000, pago.getMontoReembolsado());
        verify(onvo, times(1)).crearReembolso(eq(INTENT), anyString(), anyString(), eq(1_500_000L));
        verify(onvo, never()).crearReembolso(anyString(), anyString(), anyString(), eq(500_000L));
    }

    /** Decisión 2026-12-14: SINPE por ONVO no se reembolsa por la API; queda REEMBOLSO_PENDIENTE y se devuelve a mano. */
    @Test
    void pagoSinpeOnvo_quedaPendienteManualSinLlamarAOnvo() throws Exception {
        pago.setProveedor(Constants.PROVEEDOR_SINPE);
        pago.setMerchantToken(com.hotclick.service.pos.PosSinpeOnvoService.PREFIJO_ONVO_PI + INTENT);

        mvc.perform(post(URL))
            .andExpect(status().isAccepted())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.message").value(ReembolsoOnvoService.MSG_SINPE_MANUAL))
            .andExpect(jsonPath("$.data.codigo").value(ReembolsoOnvoService.CODIGO_SINPE_MANUAL));

        verify(onvo, never()).crearReembolso(anyString(), anyString(), anyString(), anyLong());
        assertEquals(Constants.PEDIDO_REEMBOLSO_PENDIENTE, pedido.getEstadoPedido());
        assertEquals(Constants.PAGO_REEMBOLSO_PENDIENTE, pago.getEstadoPago());
        assertEquals(15000, pago.getMontoReembolsoPendiente());
    }

    /** Un pago SINPE pagado por fuera de ONVO (sin intent) sigue con el mensaje de siempre, sin código. */
    @Test
    void pagoSinpeSinOnvo_mensajeDeSiempre() throws Exception {
        pago.setProveedor(Constants.PROVEEDOR_SINPE);
        pago.setMerchantToken("SINPE-manual-7");

        mvc.perform(post(URL))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value(ReembolsoOnvoService.MSG_SIN_PAGO_ONVO))
            .andExpect(jsonPath("$.data").doesNotExist());
    }
}
