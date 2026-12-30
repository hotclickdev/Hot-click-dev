package com.hotclick.service.reembolso;

import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoRetencionOnvo;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.PedidoRetencionOnvoRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.OnvoService.OnvoReembolso;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("Reembolso total cierra la retencion de comision ONVO; parcial no")
class ReembolsoCierraRetencionTest {

    private static final String SESION = "cs_test_sesion_fake";
    private static final String INTENT = "pi_test_intent_fake";

    private final PedidoRepository pedidoRepository = mock(PedidoRepository.class);
    private final PagoRepository pagoRepository = mock(PagoRepository.class);
    private final OnvoService onvo = mock(OnvoService.class);
    private final PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    private final PedidoRetencionOnvoRepository retencionRepo = mock(PedidoRetencionOnvoRepository.class);
    private ReembolsoOnvoService service;
    private Pedido pedido;
    private Pago pago;
    private PedidoRetencionOnvo retencion;

    @BeforeEach
    void setUp() {
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        pedido = new Pedido();
        pedido.setId(7L);
        pedido.setNumeroPedido("HC-7");
        pedido.setEstadoPedido(Constants.PEDIDO_PREPARANDO);
        pedido.setItems(new ArrayList<>());
        pago = new Pago();
        pago.setId(70L);
        pago.setPedido(pedido);
        pago.setProveedor(Constants.PROVEEDOR_ONVO);
        pago.setEstadoPago(Constants.PAGO_CAPTURADO);
        pago.setMonto(15000);
        pago.setMerchantToken(SESION);
        retencion = new PedidoRetencionOnvo();
        retencion.setPedidoId(7L);
        retencion.setFeePct(new BigDecimal("23.00"));
        when(pedidoRepository.findById(7L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(pedido));
        when(pagoRepository.findTopByPedidoId(7L)).thenReturn(Optional.of(pago));
        when(pagoRepository.findById(70L)).thenReturn(Optional.of(pago));
        when(retencionRepo.findByPedidoId(7L)).thenReturn(Optional.of(retencion));
        when(onvo.reembolsable(anyString())).thenReturn(true);
        doReturn(Map.of("id", SESION, "paymentIntentId", INTENT)).when(onvo).obtenerCheckoutSession(SESION);
        doReturn(Map.of("id", INTENT, "status", "succeeded", "amount", 1_500_000, "currency", "CRC"))
            .when(onvo).obtenerPaymentIntent(INTENT);
        when(onvo.crearReembolso(eq(INTENT), anyString(), anyString(), eq(1_500_000L)))
            .thenReturn(new OnvoReembolso("rf_test_1", "succeeded"));
        service = new ReembolsoOnvoService(pedidoRepository, pagoRepository, onvo,
            mock(ReembolsoStockService.class), txManager);
        ReflectionTestUtils.setField(service, "retencionRepo", retencionRepo);
    }

    @Test
    @DisplayName("Reembolso total: la retencion pasa de RETENIDA a REEMBOLSADA")
    void totalCierra() {
        service.reembolsar(7L);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSADO);
        assertThat(retencion.getEstado()).isEqualTo(PedidoRetencionOnvo.REEMBOLSADA);
        verify(retencionRepo).save(retencion);
    }

    @Test
    @DisplayName("Reintento: una retencion ya cerrada no se guarda otra vez")
    void reintentoIdempotente() {
        retencion.setEstado(PedidoRetencionOnvo.REEMBOLSADA);
        pago.setMontoReembolsado(pago.getMonto());
        service.cerrarRetencionSiTotal(pedido, pago);
        service.cerrarRetencionSiTotal(pedido, pago);
        assertThat(retencion.getEstado()).isEqualTo(PedidoRetencionOnvo.REEMBOLSADA);
        verify(retencionRepo, never()).save(any());
    }

    @Test
    @DisplayName("Reembolso parcial: no cierra la retencion")
    void parcialNoCierra() {
        pago.setMontoReembolsado(5000);
        service.cerrarRetencionSiTotal(pedido, pago);
        assertThat(retencion.getEstado()).isEqualTo(PedidoRetencionOnvo.RETENIDA);
        verify(retencionRepo, never()).save(any());
    }

    @Test
    @DisplayName("Pedido sin retencion: el reembolso total no falla")
    void sinRetencionNoFalla() {
        when(retencionRepo.findByPedidoId(7L)).thenReturn(Optional.empty());
        service.reembolsar(7L);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSADO);
        verify(retencionRepo, never()).save(any());
    }
}
