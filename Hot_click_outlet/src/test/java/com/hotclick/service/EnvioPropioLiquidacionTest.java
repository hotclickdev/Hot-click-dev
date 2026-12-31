package com.hotclick.service;

import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.repository.EmpresaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Envío propio y dinero: la comisión se cobra solo sobre los productos y el envío (tarifa del negocio) se le paga
 * completo al negocio, igual que cualquier envío. Con efectivo el negocio cobra en mano y no entra a la billetera.
 */
class EnvioPropioLiquidacionTest {

    private static final Long EMPRESA = 7L;
    private static final Long PEDIDO = 200L;

    private WalletService walletService;
    private AggregatorService aggregator;

    @BeforeEach
    void setUp() {
        nuevoAgregador();
    }

    private void nuevoAgregador() {
        walletService = mock(WalletService.class);
        EmpresaRepository empresaRepo = mock(EmpresaRepository.class);
        when(empresaRepo.findByIdWithPlan(EMPRESA)).thenReturn(Optional.empty());
        aggregator = new AggregatorService(walletService, mock(WalletDlqTxOps.class), empresaRepo, com.hotclick.service.fiscal.ComisionTestSupport.sinExtra());
        ReflectionTestUtils.setField(aggregator, "pctGateway", 4);
        ReflectionTestUtils.setField(aggregator, "pctFallback", new BigDecimal("9"));
    }

    private static Pedido pedido(String metodoPago, int productos, int envio) {
        Pedido p = new Pedido();
        p.setId(PEDIDO);
        Empresa e = new Empresa(); e.setId(EMPRESA); p.setEmpresa(e);
        p.setOrigen("ONLINE");
        p.setMetodoPago(metodoPago);
        p.setMetodoEnvio("ENVIO_PROPIO_NEGOCIO");
        p.setCostoEnvio(envio);
        p.setTotalPedido(productos + envio);
        return p;
    }

    private long netoAcreditado(Pedido p) {
        nuevoAgregador();
        aggregator.acreditarVentaEnTransaccion(p);
        ArgumentCaptor<Long> neto = ArgumentCaptor.forClass(Long.class);
        verify(walletService).acreditarVenta(eq(EMPRESA), neto.capture(), anyLong(), anyLong(), anyLong(), eq(PEDIDO));
        return neto.getValue();
    }

    @Test
    void tarjetaConEnvioPropio_elEnvioVaCompletoAlNegocioSinComision() {
        long sinEnvio = netoAcreditado(pedido("ONVO", 20_000, 0));
        long conEnvio = netoAcreditado(pedido("ONVO", 20_000, 3_500));
        assertThat(conEnvio - sinEnvio).isEqualTo(3_500L);
    }

    @Test
    void tarjetaConEnvioPropioGratis_acreditaSoloProductos() {
        long neto = netoAcreditado(pedido("ONVO", 20_000, 0));
        assertThat(neto).isPositive().isLessThan(20_000L);
    }

    @Test
    void liquidacion_envioNoPagaComision() {
        AggregatorService.Liquidacion l = aggregator.liquidar(EMPRESA, 23_500, 3_500);
        assertThat(l.envio()).isEqualTo(3_500L);
        assertThat(l.neto()).isEqualTo(aggregator.liquidar(EMPRESA, 20_000, 0).neto() + 3_500L);
    }

    @Test
    void liquidacion_envioNegativoSeTrataComoCero() {
        AggregatorService.Liquidacion negativo = aggregator.liquidar(EMPRESA, 20_000, -5_000);
        AggregatorService.Liquidacion cero = aggregator.liquidar(EMPRESA, 20_000, 0);
        assertThat(negativo.envio()).isZero();
        assertThat(negativo.neto()).isEqualTo(cero.neto());
        assertThat(negativo.detalle().resultado().comisionSaas()).isEqualTo(cero.detalle().resultado().comisionSaas());
    }

    @Test
    void liquidacionPedido_usaElEnvioCobradoRegistrado() {
        AggregatorService.Liquidacion l = aggregator.liquidarPedido(pedido("ONVO", 20_000, 3_500));
        assertThat(l.envio()).isEqualTo(3_500L);
        assertThat(l.neto()).isEqualTo(aggregator.liquidar(EMPRESA, 23_500, 3_500).neto());
    }

    @Test
    void efectivoConEnvioPropio_noEntraALaBilletera() {
        aggregator.acreditarVentaEnTransaccion(pedido("EFECTIVO", 20_000, 3_500));
        verify(walletService, never()).acreditarVenta(anyLong(), anyLong(), anyLong(), anyLong(), anyLong(), anyLong());
    }

    @Test
    void ramaRetenidaPorOnvo_laComisionEsSobreProductos_yLaDiferenciaDelEnvioSeAjusta() {
        // N-034 (dueño 2026-12-25): la comisión es siempre sobre los productos. ONVO retiene su % sobre el total
        // cobrado, así que lo retenido de más por el envío se informa como ajuste y se acredita al negocio.
        var repo = mock(com.hotclick.repository.PedidoRetencionOnvoRepository.class);
        var ret = new com.hotclick.model.PedidoRetencionOnvo();
        ret.setFeePct(new BigDecimal("10"));
        when(repo.findByPedidoId(PEDIDO)).thenReturn(Optional.of(ret));
        aggregator.setRetencionRepoParaTest(repo);
        AggregatorService.Liquidacion l = aggregator.liquidarPedido(pedido("ONVO", 20_000, 3_500));
        assertThat(l.retenidoOnvo()).isTrue();
        assertThat(l.envio()).isEqualTo(3_500L);
        assertThat(l.detalle().resultado().totalComision()).isEqualTo(2_000L); // 10 % de 20.000 (productos)
        assertThat(l.ajusteEnvio()).isEqualTo(350L);                           // 10 % de 3.500 que ONVO retuvo de más
        assertThat(l.neto()).isEqualTo(21_500L);                               // 23.500 - 2.000 = ONVO (21.150) + ajuste
    }

    private void conRetencion(String pct) {
        var repo = mock(com.hotclick.repository.PedidoRetencionOnvoRepository.class);
        var ret = new com.hotclick.model.PedidoRetencionOnvo();
        ret.setFeePct(new BigDecimal(pct));
        when(repo.findByPedidoId(PEDIDO)).thenReturn(Optional.of(ret));
        aggregator.setRetencionRepoParaTest(repo);
    }

    @Test
    void ajuste_tarjetaConRetencion_acreditaPctPorEnvio() {
        conRetencion("23");
        assertThat(aggregator.acreditarAjusteEnvioPropio(pedido("ONVO", 20_000, 3_000))).isZero(); // wallet mock devuelve false
        verify(walletService).acreditarAjusteEnvioPropio(EMPRESA, 690L, PEDIDO);
    }

    @Test
    void ajuste_devuelveElMontoSiSeAcredito() {
        conRetencion("10");
        when(walletService.acreditarAjusteEnvioPropio(EMPRESA, 300L, PEDIDO)).thenReturn(true);
        assertThat(aggregator.acreditarAjusteEnvioPropio(pedido("ONVO", 20_000, 3_000))).isEqualTo(300L);
    }

    @Test
    void ajuste_idempotente_loDecideElLedger() {
        conRetencion("10");
        when(walletService.acreditarAjusteEnvioPropio(EMPRESA, 300L, PEDIDO)).thenReturn(true, false);
        Pedido p = pedido("ONVO", 20_000, 3_000);
        assertThat(aggregator.acreditarAjusteEnvioPropio(p)).isEqualTo(300L);
        assertThat(aggregator.acreditarAjusteEnvioPropio(p)).isZero();
    }

    @Test
    void ajuste_noEnEfectivo() {
        conRetencion("10");
        aggregator.acreditarAjusteEnvioPropio(pedido("EFECTIVO", 20_000, 3_000));
        verify(walletService, never()).acreditarAjusteEnvioPropio(anyLong(), anyLong(), anyLong());
    }

    @Test
    void ajuste_noSinRetencionOnvo() {
        aggregator.acreditarAjusteEnvioPropio(pedido("ONVO", 20_000, 3_000)); // sin PedidoRetencionOnvo
        verify(walletService, never()).acreditarAjusteEnvioPropio(anyLong(), anyLong(), anyLong());
    }

    @Test
    void ajuste_noConEnvioGratisNiRetencionEnCero() {
        conRetencion("10");
        aggregator.acreditarAjusteEnvioPropio(pedido("ONVO", 20_000, 0));
        conRetencion("0");
        aggregator.acreditarAjusteEnvioPropio(pedido("ONVO", 20_000, 3_000));
        verify(walletService, never()).acreditarAjusteEnvioPropio(anyLong(), anyLong(), anyLong());
    }

    @Test
    void ajuste_noEnCobroDePrueba() {
        conRetencion("10");
        Pedido p = pedido("ONVO", 20_000, 3_000);
        p.setEsPrueba(true);
        aggregator.acreditarAjusteEnvioPropio(p);
        verify(walletService, never()).acreditarAjusteEnvioPropio(anyLong(), anyLong(), anyLong());
    }

    @Test
    void ajuste_tambienConEnvioDeHotClick_laBaseEsSiempreProductos() {
        conRetencion("10");
        Pedido otro = pedido("ONVO", 20_000, 3_000);
        otro.setMetodoEnvio("ENVIO_NORMAL_GAM");
        aggregator.acreditarAjusteEnvioPropio(otro);
        verify(walletService).acreditarAjusteEnvioPropio(EMPRESA, 300L, PEDIDO);
    }
}
