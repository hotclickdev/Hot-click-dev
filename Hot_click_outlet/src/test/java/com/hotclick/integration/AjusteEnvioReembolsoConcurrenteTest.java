package com.hotclick.integration;

import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.service.AggregatorService;
import com.hotclick.service.WalletService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * B1: la entrega (ajuste de envío) y el reembolso total se serializan con la fila de retención (FOR UPDATE).
 * Si el reembolso ya tiene la fila y la cierra, la entrega que llega a la vez espera, ve REEMBOLSADA y no acredita.
 * Base H2 real, dos hilos y transacciones reales. Límite: H2 (MVStore) bloquea por fila como Postgres en READ
 * COMMITTED, pero no es Postgres; el orden del caso contrario (entrega primero) lo cubre la prueba unitaria de orden.
 */
@DisplayName("[B1] Ajuste de envío vs reembolso total: serializados por la fila de retención")
class AjusteEnvioReembolsoConcurrenteTest extends BaseIntegrationTest {

    @MockitoBean private WalletService walletService;

    @Autowired private AggregatorService aggregatorService;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private PedidoRetencionOnvoRepository retencionRepo;
    @Autowired private PlatformTransactionManager txManager;

    private Pedido pedido;

    @BeforeEach
    void setUp() {
        Empresa e = new Empresa();
        e.setNombreEmpresa("Ajuste Conc");
        e.setSlug("ajuste-conc-test");
        e.setCorreoEmpresa("ajuste-conc@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        e = empresaRepository.saveAndFlush(e);
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega AC");
        b.setDireccionExacta("Calle AC 1");
        b.setTelefono("00000011");
        b.setHorarioApertura(java.time.LocalTime.of(8, 0));
        b.setHorarioCierre(java.time.LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(e);
        b.setEstado(Constants.ESTADO_ACTIVO);
        b = bodegaRepository.saveAndFlush(b);
        Pedido p = new Pedido();
        p.setNumeroPedido("ORD-AC-1");
        p.setFechaPedido(LocalDateTime.now());
        p.setEstadoPedido(Constants.PEDIDO_ENTREGADO);
        p.setUsuarioFinal(testUser);
        p.setBodega(b);
        p.setEmpresa(e);
        p.setSubtotal(15000);
        p.setTotalPedido(15000);
        p.setCostoTotalProductos(10000);
        p.setUtilidadBruta(5000);
        p.setMetodoPago("TARJETA");
        p.setMetodoEnvio("ENVIO_NORMAL");
        p.setCostoEnvio(3000);
        p.setDescuentoTotal(0);
        p.setMontoImpuesto(0);
        p.setAplicaImpuesto(false);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setItems(new ArrayList<>());
        pedido = pedidoRepository.saveAndFlush(p);
        PedidoRetencionOnvo r = new PedidoRetencionOnvo();
        r.setPedidoId(pedido.getId());
        r.setOnvoAccountId("acct_test_fake");
        r.setOnvoSessionId("cs_test_fake");
        r.setFeePct(new BigDecimal("23.00"));
        retencionRepo.saveAndFlush(r);
    }

    @AfterEach
    void tearDown() {
        retencionRepo.deleteAll();
        pedidoRepository.deleteAll();
        bodegaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("Reembolso con la fila bloqueada: la entrega concurrente espera y no acredita")
    void entregaEsperaAlReembolso() throws Exception {
        CountDownLatch reembolsoTieneLaFila = new CountDownLatch(1);
        CountDownLatch entregaArranco = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> reembolso = pool.submit(() -> new TransactionTemplate(txManager).executeWithoutResult(st -> {
                PedidoRetencionOnvo r = retencionRepo.findByPedidoIdForUpdate(pedido.getId()).orElseThrow();
                reembolsoTieneLaFila.countDown();
                try {
                    entregaArranco.await(10, TimeUnit.SECONDS);
                    Thread.sleep(1500); // la entrega ya está intentando; si no hubiera bloqueo, acreditaría ahora
                } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
                r.setEstado(PedidoRetencionOnvo.REEMBOLSADA);
                retencionRepo.save(r);
            }));
            assertThat(reembolsoTieneLaFila.await(10, TimeUnit.SECONDS)).isTrue();
            Future<Long> entrega = pool.submit(() -> {
                entregaArranco.countDown();
                return aggregatorService.acreditarAjusteEnvioPropio(pedido);
            });
            reembolso.get(30, TimeUnit.SECONDS);
            assertThat(entrega.get(30, TimeUnit.SECONDS)).as("la entrega debe ver REEMBOLSADA").isZero();
            verify(walletService, never()).acreditarAjusteEnvioPropio(anyLong(), anyLong(), anyLong());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("B1-1: la retención ya está cargada (RETENIDA) en la transacción de entrega; tras el bloqueo se relee REEMBOLSADA")
    void retencionYaCargadaSeReleeTrasElBloqueo() throws Exception {
        CountDownLatch reembolsoTieneLaFila = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Long> entrega = pool.submit(() -> new TransactionTemplate(txManager).execute(st -> {
                // Como acreditarVentaEnTransaccion: lee la retención sin bloqueo y queda en el contexto de persistencia.
                assertThat(retencionRepo.findByPedidoId(pedido.getId()).orElseThrow().getEstado())
                    .isEqualTo(PedidoRetencionOnvo.RETENIDA);
                Future<?> reembolso = pool.submit(() -> new TransactionTemplate(txManager).executeWithoutResult(s2 -> {
                    PedidoRetencionOnvo r = retencionRepo.findByPedidoIdForUpdate(pedido.getId()).orElseThrow();
                    r.setEstado(PedidoRetencionOnvo.REEMBOLSADA);
                    retencionRepo.save(r);
                    reembolsoTieneLaFila.countDown();
                    try { Thread.sleep(1500); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
                }));
                try {
                    assertThat(reembolsoTieneLaFila.await(10, TimeUnit.SECONDS)).isTrue();
                    long r = aggregatorService.acreditarAjusteEnvioPropio(pedido); // espera el commit del reembolso
                    reembolso.get(30, TimeUnit.SECONDS);
                    return r;
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            }));
            assertThat(entrega.get(60, TimeUnit.SECONDS)).as("debe ver REEMBOLSADA tras el bloqueo").isZero();
            verify(walletService, never()).acreditarAjusteEnvioPropio(anyLong(), anyLong(), anyLong());
        } finally {
            pool.shutdownNow();
        }
    }
}
