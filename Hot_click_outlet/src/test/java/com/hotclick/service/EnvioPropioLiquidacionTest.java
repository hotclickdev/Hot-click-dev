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
        aggregator = new AggregatorService(walletService, mock(WalletDlqTxOps.class), empresaRepo);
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
    void efectivoConEnvioPropio_noEntraALaBilletera() {
        aggregator.acreditarVentaEnTransaccion(pedido("EFECTIVO", 20_000, 3_500));
        verify(walletService, never()).acreditarVenta(anyLong(), anyLong(), anyLong(), anyLong(), anyLong(), anyLong());
    }

    @Test
    void ramaRetenidaPorOnvo_ONVOAplicaSuPorcentajeSobreElTotalCobrado_yElEnvioSeInforma() {
        // ONVO retiene su % sobre el total cobrado (cuenta conectada): es lo que ocurre de verdad con el dinero,
        // con o sin envío propio. La liquidación informada refleja eso y no inventa otra base.
        var repo = mock(com.hotclick.repository.PedidoRetencionOnvoRepository.class);
        var ret = new com.hotclick.model.PedidoRetencionOnvo();
        ret.setFeePct(new BigDecimal("10"));
        when(repo.findByPedidoId(PEDIDO)).thenReturn(Optional.of(ret));
        aggregator.setRetencionRepoParaTest(repo);
        AggregatorService.Liquidacion l = aggregator.liquidarPedido(pedido("ONVO", 20_000, 3_500));
        assertThat(l.retenidoOnvo()).isTrue();
        assertThat(l.envio()).isEqualTo(3_500L);
        assertThat(l.detalle().resultado().totalComision()).isEqualTo(2_350L); // 10 % de 23.500
        assertThat(l.neto()).isEqualTo(21_150L);
    }
}
