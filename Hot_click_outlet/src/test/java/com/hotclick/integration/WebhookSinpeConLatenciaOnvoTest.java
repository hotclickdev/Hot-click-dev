package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.sinpe.SinpeOnvoMarketplaceService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * CONC-02 con Spring + H2 reales y ONVO simulado LENTO: mientras el webhook SINPE espera la respuesta del GET del
 * intent, la fila del pago NO está bloqueada (antes el GET corría con el Pago FOR UPDATE y una conexión retenidas y
 * el barrido de 60 s y la consulta del comprador esperaban a la red).
 */
@DisplayName("[CONC-02] Webhook SINPE con ONVO lento: el Pago no queda bloqueado durante el GET")
class WebhookSinpeConLatenciaOnvoTest extends BaseIntegrationTest {

    private static final String INTENT = "pi_conc02_lento";
    private static final String TOKEN = SinpeOnvoMarketplaceService.PREFIJO + INTENT;

    @MockitoBean private OnvoService onvoService;
    @Autowired private SinpeOnvoMarketplaceService sinpe;
    @Autowired private PagoRepository pagoRepository;
    @Autowired private PedidoRepository pedidoRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private PlatformTransactionManager txManager;

    private Empresa empresa;
    private Bodega bodega;

    @BeforeEach
    void armar() {
        // SinpeOnvoMarketplaceService.timeoutMinutos() solo afecta a destinoDisponible(); aquí no se usa.
        when(onvoService.isMockMode()).thenReturn(false);
        when(onvoService.isPagosDisponibles()).thenReturn(true);
        when(onvoService.modoEsperado()).thenReturn("live");
        empresa = new Empresa();
        empresa.setNombreEmpresa("Conc02 Inc");
        empresa.setSlug("conc02-" + System.nanoTime());
        empresa.setCorreoEmpresa("conc02" + System.nanoTime() + "@test.cr");
        empresa.setEstadoEmpresa("ACTIVO");
        empresa.setFechaRegistro(LocalDateTime.now(Constants.ZONA_CR));
        empresa = empresaRepository.saveAndFlush(empresa);
        bodega = new Bodega();
        bodega.setNombreBodega("Bodega Conc02");
        bodega.setDireccionExacta("Calle Test");
        bodega.setTelefono("00000008");
        bodega.setHorarioApertura(java.time.LocalTime.of(8, 0));
        bodega.setHorarioCierre(java.time.LocalTime.of(18, 0));
        bodega.setAdminCliente(adminUser);
        bodega.setEmpresa(empresa);
        bodega.setEstado(Constants.ESTADO_ACTIVO);
        bodega = bodegaRepository.saveAndFlush(bodega);

        Pedido p = new Pedido();
        p.setNumeroPedido("C02-" + System.nanoTime());
        p.setFechaPedido(LocalDateTime.now(Constants.ZONA_CR));
        p.setEstadoPedido(Constants.PEDIDO_PENDIENTE);
        p.setOrigen("WEB");
        p.setUsuarioFinal(testUser);
        p.setBodega(bodega);
        p.setEmpresa(empresa);
        p.setSubtotal(10000);
        p.setTotalPedido(10000);
        p.setCostoTotalProductos(7000);
        p.setUtilidadBruta(3000);
        p.setMetodoPago(Constants.PROVEEDOR_SINPE);
        p.setMetodoEnvio(Constants.ENVIO_RETIRO);
        p.setCostoEnvio(0);
        p.setDescuentoTotal(0);
        p.setMontoImpuesto(0);
        p.setAplicaImpuesto(false);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p = pedidoRepository.saveAndFlush(p);

        Pago pago = new Pago();
        pago.setMerchantToken(TOKEN);
        pago.setMonto(10000);
        pago.setMoneda("CRC");
        pago.setProveedor(Constants.PROVEEDOR_SINPE);
        pago.setEstadoPago(Constants.PAGO_PENDIENTE);
        pago.setPedido(p);
        pago.setUsuario(testUser);
        pago.setFechaCreacion(LocalDateTime.now(Constants.ZONA_CR));
        pagoRepository.saveAndFlush(pago);
    }

    @AfterEach
    void limpiar() {
        pagoRepository.deleteAll();
        pedidoRepository.deleteAll();
        bodegaRepository.deleteAll();
        usuarioRepository.findAll().stream()
            .filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("GET a ONVO de 1,5 s en curso: otra transacción toma el lock del pago al instante; el webhook responde EN_ESPERA sin cambiar nada")
    void pagoNoBloqueadoDuranteElGet() throws Exception {
        CountDownLatch enRed = new CountDownLatch(1);
        when(onvoService.obtenerPaymentIntent(anyString())).thenAnswer(inv -> {
            enRed.countDown();
            Thread.sleep(1500); // ONVO lento
            return Map.<String, Object>of("id", INTENT, "status", "processing", "amount", 1_000_000L,
                "currency", "CRC", "mode", "live");
        });
        ExecutorService hilo = Executors.newSingleThreadExecutor();
        try {
            Future<SinpeOnvoMarketplaceService.Resultado> webhook =
                hilo.submit(() -> sinpe.confirmarPorWebhook("payment-intent.succeeded", INTENT));
            assertThat(enRed.await(20, TimeUnit.SECONDS)).as("el webhook ya está esperando a ONVO").isTrue();

            long t0 = System.nanoTime();
            Boolean bloqueado = new TransactionTemplate(txManager).execute(s ->
                pagoRepository.findByMerchantTokenForUpdate(TOKEN).isPresent());
            long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);

            assertThat(bloqueado).isTrue();
            assertThat(ms).as("tomar el lock del pago no espera al GET de ONVO (1,5 s)").isLessThan(1_000);
            assertThat(webhook.get(30, TimeUnit.SECONDS)).isEqualTo(SinpeOnvoMarketplaceService.Resultado.EN_ESPERA);
            assertThat(pagoRepository.findByMerchantToken(TOKEN).orElseThrow().getEstadoPago())
                .isEqualTo(Constants.PAGO_PENDIENTE);
            System.out.println("[conc02-it] lock del pago tomado en " + ms + " ms con el GET de ONVO en curso");
        } finally {
            hilo.shutdownNow();
        }
    }
}
