package com.hotclick.service.reembolso;

import com.hotclick.model.MovimientoStock;
import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.PedidoReembolso;
import com.hotclick.model.Producto;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoReembolsoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.OnvoService.OnvoReembolso;
import com.hotclick.service.payment.PedidoGrupoService;
import com.hotclick.service.pos.PosSinpeOnvoService;
import com.hotclick.service.reembolso.ReembolsoOnvoService.ReembolsoException;
import com.hotclick.service.reembolso.ReembolsoOnvoService.ResolucionManual;
import com.hotclick.service.reembolso.ReembolsoOnvoService.Resultado;
import com.hotclick.service.reembolso.ReembolsoOnvoService.WebhookResultado;
import com.hotclick.service.stock.StockMovimientoSupport;
import com.hotclick.service.wallet.WalletCreditService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * F3b-002: compra de 3 negocios (₡63.645 = 16.345 + 21.800 + 25.500), un cobro de ONVO y 3 pedidos del mismo grupo.
 * Cada pedido se reembolsa por separado con un reembolso parcial; el resto del grupo no cambia.
 */
@DisplayName("Reembolso por pedido (paquete) de una compra con varios negocios")
class ReembolsoPorPedidoTest {

    private static final String SESION = "cs_test_sesion_grupo";
    private static final String INTENT = "pi_test_intent_grupo";
    private static final String GRUPO = "GP-TEST-3NEGOCIOS";
    private static final int TOTAL_A = 16_345;
    private static final int TOTAL_B = 21_800;
    private static final int TOTAL_C = 25_500;
    private static final int TOTAL = TOTAL_A + TOTAL_B + TOTAL_C;

    private final PedidoRepository pedidoRepository = mock(PedidoRepository.class);
    private final PagoRepository pagoRepository = mock(PagoRepository.class);
    private final ProductoRepository productoRepository = mock(ProductoRepository.class);
    private final StockMovimientoSupport movimientos = mock(StockMovimientoSupport.class);
    private final OnvoService onvo = mock(OnvoService.class);
    private final PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    private final PedidoReembolsoRepository reembolsoRepository = mock(PedidoReembolsoRepository.class);
    private final WalletCreditService wallet = mock(WalletCreditService.class);

    private final Map<Long, PedidoReembolso> filas = new ConcurrentHashMap<>();
    private final AtomicLong secuencia = new AtomicLong(1);
    /** Céntimos que el ONVO simulado ya devolvió del cobro. */
    private final AtomicLong devueltoEnOnvo = new AtomicLong();
    private final List<Long> postsEnCentimos = new CopyOnWriteArrayList<>();
    private final List<Long> reversasDeCredito = new CopyOnWriteArrayList<>();

    private Pedido pa;
    private Pedido pb;
    private Pedido pc;
    private Producto prodA;
    private Producto prodB;
    private Producto prodC;
    private Pago pago;
    private ReembolsoOnvoService service;
    private ReembolsoPorPedidoService porPedido;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        prodA = producto(51L, 10);
        prodB = producto(52L, 20);
        prodC = producto(53L, 30);
        pa = pedido(321L, "HC-321", TOTAL_A, prodA, 1);
        pb = pedido(322L, "HC-322", TOTAL_B, prodB, 2);
        pc = pedido(323L, "HC-323", TOTAL_C, prodC, 1);
        pago = new Pago();
        pago.setId(91L);
        pago.setPedido(pa);
        pago.setProveedor(Constants.PROVEEDOR_ONVO);
        pago.setEstadoPago(Constants.PAGO_CAPTURADO);
        pago.setMonto(TOTAL);
        pago.setMerchantToken(SESION);

        List<Pedido> grupo = List.of(pa, pb, pc);
        for (Pedido p : grupo) {
            when(pedidoRepository.findById(p.getId())).thenReturn(Optional.of(p));
            when(pedidoRepository.findByIdForUpdate(p.getId())).thenReturn(Optional.of(p));
        }
        when(pedidoRepository.findByGrupoPagoOrderByIdAsc(GRUPO)).thenReturn(grupo);
        when(pedidoRepository.findByGrupoPagoForUpdateOrderById(GRUPO)).thenReturn(grupo);
        when(pedidoRepository.save(any(Pedido.class))).thenAnswer(inv -> inv.getArgument(0));
        // El Pago vive en el paquete 1; los paquetes 2 y 3 no lo encuentran por su id (como en la base real).
        when(pagoRepository.findTopByPedidoId(321L)).thenReturn(Optional.of(pago));
        when(pagoRepository.findById(91L)).thenReturn(Optional.of(pago));
        when(pagoRepository.save(any(Pago.class))).thenAnswer(inv -> inv.getArgument(0));

        when(reembolsoRepository.findByPedidoId(anyLong()))
            .thenAnswer(inv -> Optional.ofNullable(filas.get(inv.getArgument(0))));
        when(reembolsoRepository.findByPagoId(91L)).thenAnswer(inv -> new ArrayList<>(filas.values()));
        when(reembolsoRepository.findByOnvoReembolsoId(anyString())).thenAnswer(inv -> filas.values().stream()
            .filter(f -> inv.getArgument(0).equals(f.getOnvoReembolsoId())).findFirst());
        when(reembolsoRepository.save(any(PedidoReembolso.class))).thenAnswer(inv -> {
            PedidoReembolso f = inv.getArgument(0);
            if (f.getId() == null) ReflectionTestUtils.setField(f, "id", secuencia.getAndIncrement());
            filas.put(f.getPedidoId(), f);
            return f;
        });

        when(onvo.reembolsable(anyString())).thenReturn(true);
        doReturn(Map.of("id", SESION, "paymentIntentId", INTENT)).when(onvo).obtenerCheckoutSession(SESION);
        doAnswer(inv -> intentActual()).when(onvo).obtenerPaymentIntent(INTENT);
        when(onvo.crearReembolso(eq(INTENT), anyString(), anyString(), anyLong())).thenAnswer(inv -> {
            long centimos = inv.getArgument(3);
            postsEnCentimos.add(centimos);
            devueltoEnOnvo.addAndGet(centimos);
            return new OnvoReembolso("rf_test_" + postsEnCentimos.size(), "succeeded");
        });

        when(productoRepository.findAllByIdsForUpdate(anyList())).thenAnswer(inv -> {
            List<Long> ids = inv.getArgument(0);
            return List.of(prodA, prodB, prodC).stream().filter(p -> ids.contains(p.getId())).toList();
        });
        when(movimientos.buildMovimiento(any(), anyString(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), any(), any()))
            .thenAnswer(inv -> {
                MovimientoStock m = new MovimientoStock();
                m.setTipoMovimiento(inv.getArgument(1));
                m.setCantidad(inv.getArgument(2));
                return m;
            });
        when(wallet.registrarDevolucion(anyLong())).thenAnswer(inv -> {
            reversasDeCredito.add(inv.getArgument(0));
            return true;
        });

        ReembolsoStockService stock = new ReembolsoStockService(productoRepository, movimientos);
        PedidoGrupoService grupoService = new PedidoGrupoService(pedidoRepository, pagoRepository);
        porPedido = new ReembolsoPorPedidoService(pedidoRepository, pagoRepository, onvo, stock, reembolsoRepository,
            grupoService, txManager);
        ReflectionTestUtils.setField(porPedido, "walletCredit", wallet);
        service = new ReembolsoOnvoService(pedidoRepository, pagoRepository, onvo, stock, txManager);
        service.setPorPedido(porPedido);
    }

    // ---------------------------------------------------------------- tarjeta

    @Test
    @DisplayName("Reembolsar el 2.º: ONVO recibe solo ₡21.800; solo el pedido 322 se cancela, repone stock y revierte crédito")
    void reembolsaSoloElSegundo() {
        Resultado r = service.reembolsar(322L);

        assertThat(r.status()).isEqualTo(200);
        assertThat(postsEnCentimos).containsExactly(2_180_000L);
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_CANCELADO);
        assertThat(pa.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(pc.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(prodB.getStockActual()).isEqualTo(22);
        assertThat(prodA.getStockActual()).isEqualTo(10);
        assertThat(prodC.getStockActual()).isEqualTo(30);
        assertThat(reversasDeCredito).containsExactly(322L);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_CAPTURADO);
        assertThat(pago.getMontoReembolsado()).isEqualTo(TOTAL_B);
        assertThat(filas.get(322L).getEstado()).isEqualTo(PedidoReembolso.COMPLETADO);
        assertThat(filas).doesNotContainKeys(321L, 323L);
    }

    @Test
    @DisplayName("Después del 2.º se reembolsan el 1.º y el 3.º: la suma de reembolsos de ONVO es ₡63.645 y el pago queda REEMBOLSADO")
    void reembolsaLosTresPorSeparado() {
        service.reembolsar(322L);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_CAPTURADO);
        service.reembolsar(321L);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_CAPTURADO);
        assertThat(pago.getMontoReembolsado()).isEqualTo(TOTAL_A + TOTAL_B);
        service.reembolsar(323L);

        assertThat(postsEnCentimos).containsExactly(2_180_000L, 1_634_500L, 2_550_000L);
        assertThat(postsEnCentimos.stream().mapToLong(Long::longValue).sum()).isEqualTo(6_364_500L);
        assertThat(pago.getMontoReembolsado()).isEqualTo(TOTAL);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSADO);
        assertThat(List.of(pa, pb, pc)).allSatisfy(p -> assertThat(p.getEstadoPedido()).isEqualTo(Constants.PEDIDO_CANCELADO));
        assertThat(prodA.getStockActual()).isEqualTo(11);
        assertThat(prodB.getStockActual()).isEqualTo(22);
        assertThat(prodC.getStockActual()).isEqualTo(31);
        assertThat(reversasDeCredito).containsExactlyInAnyOrder(321L, 322L, 323L);
    }

    @Test
    @DisplayName("Intento de exceder lo cobrado: 409 sin llamar a ONVO (montos de sobreventa ya devueltos)")
    void noExcedeLoCobrado() {
        pago.setMontoReembolsado(50_000);
        assertThatThrownBy(() -> service.reembolsar(322L)).isInstanceOfSatisfying(ReembolsoException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(409);
            assertThat(e.getMessage()).isEqualTo(ReembolsoPorPedidoService.MSG_EXCEDE);
        });
        assertThat(postsEnCentimos).isEmpty();
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(filas).isEmpty();
    }

    @Test
    @DisplayName("Si los pedidos del grupo no suman lo cobrado: 409 y no se devuelve nada")
    void grupoQueNoCuadra() {
        pc.setTotalPedido(TOTAL_C + 1);
        assertThatThrownBy(() -> service.reembolsar(322L)).isInstanceOfSatisfying(ReembolsoException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(409);
            assertThat(e.getMessage()).isEqualTo(ReembolsoPorPedidoService.MSG_GRUPO_NO_CUADRA);
        });
        assertThat(postsEnCentimos).isEmpty();
    }

    @Test
    @DisplayName("Doble clic: el segundo reembolso del mismo pedido es 409 y ONVO recibe uno solo")
    void dobleClic() {
        service.reembolsar(322L);
        assertThatThrownBy(() -> service.reembolsar(322L)).isInstanceOfSatisfying(ReembolsoException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(409);
            assertThat(e.getMessage()).isEqualTo(ReembolsoOnvoService.MSG_YA_REEMBOLSADO);
        });
        assertThat(postsEnCentimos).hasSize(1);
        assertThat(pago.getMontoReembolsado()).isEqualTo(TOTAL_B);
        assertThat(prodB.getStockActual()).isEqualTo(22);
        assertThat(reversasDeCredito).containsExactly(322L);
    }

    @Test
    @DisplayName("5 peticiones simultáneas sobre el mismo pedido: un solo reembolso en ONVO")
    void cincoSimultaneasMismoPedido() throws Exception {
        simularLockDeFila();
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger rechazadas = new AtomicInteger();
        correrEnParalelo(5, i -> {
            try {
                service.reembolsar(322L);
                ok.incrementAndGet();
            } catch (ReembolsoException e) {
                assertThat(e.getStatus()).isEqualTo(409);
                rechazadas.incrementAndGet();
            }
        });
        assertThat(ok.get()).isEqualTo(1);
        assertThat(rechazadas.get()).isEqualTo(4);
        assertThat(postsEnCentimos).containsExactly(2_180_000L);
        assertThat(pago.getMontoReembolsado()).isEqualTo(TOTAL_B);
        assertThat(prodB.getStockActual()).isEqualTo(22);
        assertThat(reversasDeCredito).containsExactly(322L);
    }

    @Test
    @DisplayName("Los 3 pedidos a la vez: una devolución por pedido y la suma nunca pasa de ₡63.645")
    void tresPedidosSimultaneos() throws Exception {
        simularLockDeFila();
        long[] ids = {321L, 322L, 323L};
        AtomicInteger ok = new AtomicInteger();
        correrEnParalelo(3, i -> {
            try {
                service.reembolsar(ids[i]);
                ok.incrementAndGet();
            } catch (ReembolsoException e) {
                throw new AssertionError("no debía fallar: " + e.getMessage(), e);
            }
        });
        assertThat(ok.get()).isEqualTo(3);
        assertThat(postsEnCentimos).hasSize(3);
        assertThat(postsEnCentimos.stream().mapToLong(Long::longValue).sum()).isEqualTo(6_364_500L);
        assertThat(pago.getMontoReembolsado()).isEqualTo(TOTAL);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSADO);
    }

    @Test
    @DisplayName("ONVO ya tiene un reembolso que no conocemos (receivedAmount menor): 409 y no se pide otro")
    void onvoConReembolsoDesconocido() {
        devueltoEnOnvo.set(1_000_000L);
        assertThatThrownBy(() -> service.reembolsar(322L)).isInstanceOfSatisfying(ReembolsoException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(409);
            assertThat(e.getMessage()).isEqualTo(ReembolsoPorPedidoService.MSG_ONVO_DISTINTO);
        });
        assertThat(postsEnCentimos).isEmpty();
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(filas.get(322L).getEstado()).isEqualTo(PedidoReembolso.RECHAZADO);
    }

    @Test
    @DisplayName("ONVO rechaza (400): nada se devuelve, el pedido vuelve a PAGADO y se puede reintentar")
    void rechazoDefinitivoSePuedeReintentar() {
        when(onvo.crearReembolso(eq(INTENT), anyString(), anyString(), anyLong())).thenThrow(
            HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "Bad Request", null,
                "{\"message\":[\"amount must be positive\"]}".getBytes(), null));
        assertThatThrownBy(() -> service.reembolsar(322L)).isInstanceOfSatisfying(ReembolsoException.class,
            e -> assertThat(e.getStatus()).isEqualTo(422));
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(filas.get(322L).getEstado()).isEqualTo(PedidoReembolso.RECHAZADO);
        assertThat(pago.getMontoReembolsado()).isNull();
        assertThat(prodB.getStockActual()).isEqualTo(20);

        reset(onvo);
        when(onvo.reembolsable(anyString())).thenReturn(true);
        doReturn(Map.of("id", SESION, "paymentIntentId", INTENT)).when(onvo).obtenerCheckoutSession(SESION);
        doAnswer(inv -> intentActual()).when(onvo).obtenerPaymentIntent(INTENT);
        when(onvo.crearReembolso(eq(INTENT), anyString(), anyString(), anyLong()))
            .thenReturn(new OnvoReembolso("rf_test_ok", "succeeded"));
        assertThat(service.reembolsar(322L).status()).isEqualTo(200);
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_CANCELADO);
    }

    @Test
    @DisplayName("ONVO sin respuesta clara: el pedido queda reservado y un reintento NO manda otro reembolso")
    void sinRespuestaNoSeRepite() {
        when(onvo.crearReembolso(eq(INTENT), anyString(), anyString(), anyLong()))
            .thenThrow(new ResourceAccessException("timeout"));
        assertThatThrownBy(() -> service.reembolsar(322L)).isInstanceOfSatisfying(ReembolsoException.class,
            e -> assertThat(e.getStatus()).isEqualTo(502));
        assertThat(filas.get(322L).getEstado()).isEqualTo(PedidoReembolso.EN_VUELO);
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_REEMBOLSO_PENDIENTE);

        assertThatThrownBy(() -> service.reembolsar(322L)).isInstanceOfSatisfying(ReembolsoException.class,
            e -> assertThat(e.getStatus()).isEqualTo(409));
        verify(onvo, times(1)).crearReembolso(anyString(), anyString(), anyString(), anyLong());
        assertThat(pa.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
    }

    @Test
    @DisplayName("Refund pending: queda en curso (202); el webhook succeeded cierra solo ese pedido")
    void pendienteYWebhook() {
        when(onvo.crearReembolso(eq(INTENT), anyString(), anyString(), anyLong()))
            .thenReturn(new OnvoReembolso("rf_test_pend", "pending"));
        Resultado r = service.reembolsar(322L);
        assertThat(r.status()).isEqualTo(202);
        assertThat(filas.get(322L).getEstado()).isEqualTo(PedidoReembolso.PENDIENTE);
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_REEMBOLSO_PENDIENTE);

        when(pagoRepository.findByOnvoReembolsoId("rf_test_pend")).thenReturn(Optional.empty());
        when(onvo.obtenerReembolso("rf_test_pend")).thenReturn(new OnvoReembolso("rf_test_pend", "pending"));
        assertThat(service.resolverPorWebhook("rf_test_pend")).isEqualTo(WebhookResultado.PENDIENTE);
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_REEMBOLSO_PENDIENTE);

        when(onvo.obtenerReembolso("rf_test_pend")).thenReturn(new OnvoReembolso("rf_test_pend", "succeeded"));
        assertThat(service.resolverPorWebhook("rf_test_pend")).isEqualTo(WebhookResultado.RESUELTO);
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_CANCELADO);
        assertThat(pa.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(pc.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(pago.getMontoReembolsado()).isEqualTo(TOTAL_B);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_CAPTURADO);
        assertThat(prodB.getStockActual()).isEqualTo(22);
        // Otro webhook del mismo refund no suma dos veces.
        assertThat(service.resolverPorWebhook("rf_test_pend")).isEqualTo(WebhookResultado.YA_RESUELTO);
        assertThat(pago.getMontoReembolsado()).isEqualTo(TOTAL_B);
    }

    @Test
    @DisplayName("Un pedido ya cancelado a mano (cobro capturado) también se devuelve por su monto y no repone stock dos veces")
    void canceladoSeDevuelveIgual() {
        pb.setEstadoPedido(Constants.PEDIDO_CANCELADO);
        pb.setStockRepuestoEn(LocalDateTime.now());
        assertThat(service.reembolsar(322L).status()).isEqualTo(200);
        assertThat(postsEnCentimos).containsExactly(2_180_000L);
        assertThat(prodB.getStockActual()).isEqualTo(20);
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_CANCELADO);
    }

    @Test
    @DisplayName("Pedido ya enviado (no reembolsable): 409 por estado")
    void pedidoEnviado409() {
        pb.setEstadoPedido(Constants.PEDIDO_ENVIADO);
        assertThatThrownBy(() -> service.reembolsar(322L)).isInstanceOfSatisfying(ReembolsoException.class,
            e -> assertThat(e.getStatus()).isEqualTo(409));
        assertThat(postsEnCentimos).isEmpty();
    }

    @Test
    @DisplayName("Reembolso del cobro completo ya pendiente (flujo anterior) sobre un grupo: 409 claro, no se aplica a un pedido")
    void legacyPendiente409() {
        pago.setEstadoPago(Constants.PAGO_REEMBOLSO_PENDIENTE);
        pa.setEstadoPedido(Constants.PEDIDO_REEMBOLSO_PENDIENTE);
        assertThatThrownBy(() -> service.reembolsar(322L)).isInstanceOfSatisfying(ReembolsoException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(409);
            assertThat(e.getMessage()).isEqualTo(ReembolsoPorPedidoService.MSG_LEGACY);
        });
        assertThatThrownBy(() -> service.resolverManual(321L, ResolucionManual.DEVUELTO, true, "admin"))
            .isInstanceOfSatisfying(ReembolsoException.class, e -> {
                assertThat(e.getStatus()).isEqualTo(409);
                assertThat(e.getMessage()).isEqualTo(ReembolsoPorPedidoService.MSG_LEGACY);
            });
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSO_PENDIENTE);
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(pc.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(postsEnCentimos).isEmpty();
    }

    // ---------------------------------------------------------------- SINPE por ONVO (manual)

    private void pagoSinpe() {
        pago.setProveedor(Constants.PROVEEDOR_SINPE);
        pago.setMerchantToken(PosSinpeOnvoService.PREFIJO_ONVO_PI + INTENT);
    }

    @Test
    @DisplayName("SINPE: reembolsar el 2.º deja SOLO ese pedido en REEMBOLSO_PENDIENTE (202) con su monto y sin llamar a ONVO")
    void sinpeQuedaPendienteSoloEseOtro() {
        pagoSinpe();
        Resultado r = service.reembolsar(322L);
        assertThat(r.status()).isEqualTo(202);
        assertThat(r.codigo()).isEqualTo(ReembolsoOnvoService.CODIGO_SINPE_MANUAL);
        assertThat(r.mensaje()).contains("₡21800");
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_REEMBOLSO_PENDIENTE);
        assertThat(pa.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(pc.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_CAPTURADO);
        assertThat(service.reembolsar(322L).status()).isEqualTo(202);
        verify(onvo, never()).crearReembolso(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("SINPE manual DEVUELTO: aplica SOLO al pedido indicado; el pago NO queda reembolsado y los demás siguen PAGADO")
    void sinpeDevueltoSoloElPedidoIndicado() {
        pagoSinpe();
        service.reembolsar(322L);
        Resultado r = service.resolverManual(322L, ResolucionManual.DEVUELTO, true, "admin@test");

        assertThat(r.status()).isEqualTo(200);
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_CANCELADO);
        assertThat(pa.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(pc.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_CAPTURADO);
        assertThat(pago.getMontoReembolsado()).isEqualTo(TOTAL_B);
        assertThat(prodB.getStockActual()).isEqualTo(22);
        assertThat(prodA.getStockActual()).isEqualTo(10);
        assertThat(reversasDeCredito).containsExactly(322L);
        assertThat(filas.get(322L).getResolucion()).isEqualTo("DEVUELTO");
        // Registrarlo otra vez: 409, no suma dos veces.
        assertThatThrownBy(() -> service.resolverManual(322L, ResolucionManual.DEVUELTO, true, "admin@test"))
            .isInstanceOfSatisfying(ReembolsoException.class, e -> assertThat(e.getStatus()).isEqualTo(409));
        assertThat(pago.getMontoReembolsado()).isEqualTo(TOTAL_B);
        // El resto del grupo se cierra uno a uno; el pago pasa a REEMBOLSADO solo con el último.
        service.reembolsar(321L);
        service.resolverManual(321L, ResolucionManual.DEVUELTO, true, "admin@test");
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_CAPTURADO);
        service.reembolsar(323L);
        service.resolverManual(323L, ResolucionManual.DEVUELTO, true, "admin@test");
        assertThat(pago.getMontoReembolsado()).isEqualTo(TOTAL);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSADO);
    }

    @Test
    @DisplayName("SINPE manual: DEVUELTO exige confirmar; NO_DEVUELTO restaura el pedido a PAGADO y libera el monto")
    void sinpeConfirmacionYNoDevuelto() {
        pagoSinpe();
        service.reembolsar(322L);
        assertThatThrownBy(() -> service.resolverManual(322L, ResolucionManual.DEVUELTO, false, "admin"))
            .isInstanceOfSatisfying(ReembolsoException.class, e -> assertThat(e.getStatus()).isEqualTo(400));
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_REEMBOLSO_PENDIENTE);

        Resultado r = service.resolverManual(322L, ResolucionManual.NO_DEVUELTO, false, "admin");
        assertThat(r.status()).isEqualTo(200);
        assertThat(pb.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(pago.getMontoReembolsado()).isNull();
        assertThat(filas.get(322L).getEstado()).isEqualTo(PedidoReembolso.RECHAZADO);
        assertThat(prodB.getStockActual()).isEqualTo(20);
        // Sin reembolso pendiente: resolver otra vez es 409.
        assertThatThrownBy(() -> service.resolverManual(322L, ResolucionManual.DEVUELTO, true, "admin"))
            .isInstanceOfSatisfying(ReembolsoException.class, e -> assertThat(e.getStatus()).isEqualTo(409));
    }

    @Test
    @DisplayName("SINPE: dos pendientes a la vez cuentan contra lo cobrado; no se puede reservar de más")
    void sinpeReservasCuentanContraElTope() {
        pagoSinpe();
        service.reembolsar(321L);
        service.reembolsar(322L);
        pago.setMontoReembolsado(TOTAL_C + 1); // simula lo ya devuelto fuera de la plataforma
        assertThatThrownBy(() -> service.reembolsar(323L)).isInstanceOfSatisfying(ReembolsoException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(409);
            assertThat(e.getMessage()).isEqualTo(ReembolsoPorPedidoService.MSG_EXCEDE);
        });
        assertThat(pc.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
    }

    // ---------------------------------------------------------------- aplica()

    @Test
    @DisplayName("Un pedido sin grupo o con un solo pedido no usa el reembolso por pedido (sigue el cobro completo)")
    void pedidoSimpleNoAplica() {
        Pedido solo = pedido(900L, "HC-900", 5000, prodA, 1);
        solo.setGrupoPago(null);
        when(pedidoRepository.findById(900L)).thenReturn(Optional.of(solo));
        assertThat(porPedido.aplica(900L)).isFalse();
        solo.setGrupoPago("GP-SOLO");
        when(pedidoRepository.findByGrupoPagoOrderByIdAsc("GP-SOLO")).thenReturn(List.of(solo));
        assertThat(porPedido.aplica(900L)).isFalse();
        assertThat(porPedido.aplica(322L)).isTrue();
    }

    // ---------------------------------------------------------------- utilidades

    private Pedido pedido(Long id, String numero, int total, Producto producto, int cantidad) {
        Pedido p = new Pedido();
        p.setId(id);
        p.setNumeroPedido(numero);
        p.setGrupoPago(GRUPO);
        p.setEstadoPedido(Constants.PEDIDO_PAGADO);
        p.setTotalPedido(total);
        PedidoItem item = new PedidoItem();
        item.setProducto(producto);
        item.setCantidad(cantidad);
        p.setItems(new ArrayList<>(List.of(item)));
        p.setStockDescontadoEn(LocalDateTime.now());
        return p;
    }

    private static Producto producto(Long id, int stock) {
        Producto p = new Producto();
        p.setId(id);
        p.setStockActual(stock);
        p.setStockReservado(0);
        return p;
    }

    /** Intent simulado: amount fijo, receivedAmount baja con lo devuelto y el estado pasa a partially_refunded. */
    private Map<String, Object> intentActual() {
        long devuelto = devueltoEnOnvo.get();
        long total = TOTAL * 100L;
        Map<String, Object> mapa = new HashMap<>();
        mapa.put("id", INTENT);
        mapa.put("status", devuelto == 0 ? "succeeded" : devuelto >= total ? "refunded" : "partially_refunded");
        mapa.put("amount", total);
        mapa.put("receivedAmount", total - devuelto);
        mapa.put("currency", "CRC");
        return mapa;
    }

    /** Una sola transacción a la vez, como el FOR UPDATE sobre el grupo. */
    private void simularLockDeFila() {
        ReentrantLock fila = new ReentrantLock(true);
        when(txManager.getTransaction(any())).thenAnswer(inv -> {
            fila.lock();
            return new SimpleTransactionStatus();
        });
        org.mockito.stubbing.Answer<Object> soltar = inv -> {
            fila.unlock();
            return null;
        };
        doAnswer(soltar).when(txManager).commit(any());
        doAnswer(soltar).when(txManager).rollback(any());
    }

    private interface Tarea { void correr(int i) throws Exception; }

    private static void correrEnParalelo(int n, Tarea tarea) throws Exception {
        CountDownLatch salida = new CountDownLatch(1);
        List<Throwable> errores = Collections.synchronizedList(new ArrayList<>());
        List<Thread> hilos = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            final int idx = i;
            Thread t = new Thread(() -> {
                try {
                    salida.await();
                    tarea.correr(idx);
                } catch (Throwable e) {
                    errores.add(e);
                }
            });
            hilos.add(t);
            t.start();
        }
        salida.countDown();
        for (Thread t : hilos) t.join(20_000);
        assertThat(errores).isEmpty();
    }
}
