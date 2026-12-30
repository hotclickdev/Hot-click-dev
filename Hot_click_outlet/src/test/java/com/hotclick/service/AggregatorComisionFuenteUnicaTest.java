package com.hotclick.service;

import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.model.Plan;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PedidoRetencionOnvoRepository;
import com.hotclick.service.fiscal.ComisionEfectivaService;
import com.hotclick.service.fiscal.ComisionTestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Una sola fuente del % de comisión: el camino de la billetera (Modo A) usa el mismo desglose que ve el admin y que se
 * envía a ONVO. Cifras exactas con producto ₡12.345 + envío ₡4.000 (total ₡16.345). Extra "13" = interruptor de
 * factura apagado (comportamiento actual); extra "0" = lo que entrega la fuente con el interruptor encendido.
 */
@DisplayName("Comisión: fuente única y misma base (productos en Modo A; total cobrado en la retención ONVO)")
class AggregatorComisionFuenteUnicaTest {

    private static final Long EMP = 7L;
    private static final long PRODUCTO = 12_345, ENVIO = 4_000;

    private record Caso(String plan, String pct, String situacion, boolean verificado) {}

    private static Empresa empresa(Caso c) {
        Plan p = new Plan();
        p.setNombre(c.plan());
        p.setComisionPorcentaje(new BigDecimal(c.pct()));
        Empresa e = new Empresa();
        e.setId(EMP);
        e.setPlan(p);
        e.setSituacionFiscal(c.situacion());
        e.setFiscalVerificado(c.verificado());
        return e;
    }

    private static AggregatorService agg(Caso c, ComisionEfectivaService fuente) {
        EmpresaRepository repo = mock(EmpresaRepository.class);
        when(repo.findByIdWithPlan(EMP)).thenReturn(Optional.of(empresa(c)));
        AggregatorService a = new AggregatorService(mock(WalletService.class),
            mock(WalletDlqTxOps.class), repo, fuente);
        ReflectionTestUtils.setField(a, "pctGateway", 4);
        ReflectionTestUtils.setField(a, "pctFallback", new BigDecimal("9"));
        return a;
    }

    private void verifica(Caso c, String extra, String pctEsperado, long comision, long netoConEnvio) {
        ComisionEfectivaService fuente = ComisionTestSupport.conExtra(extra);
        AggregatorService a = agg(c, fuente);
        var l = a.liquidar(EMP, PRODUCTO + ENVIO, ENVIO);
        assertThat(l.detalle().porcentaje()).isEqualByComparingTo(pctEsperado);
        // misma fuente: el % de la billetera es el que ve el admin y recibe ONVO
        assertThat(l.detalle().porcentaje()).isEqualByComparingTo(fuente.porcentajeEfectivo(empresa(c)));
        assertThat(l.detalle().resultado().totalComision()).isEqualTo(comision);
        assertThat(l.neto()).isEqualTo(netoConEnvio);
        assertThat(l.envio()).isEqualTo(ENVIO);
    }

    @Test @DisplayName("Emprendedor no inscrito: interruptor apagado 23 % / encendido 10 %")
    void emprendedorNoInscrito() {
        var c = new Caso("EMPRENDEDOR", "10", "NO_INSCRITO", false);
        verifica(c, "13", "23.00", 2_839, 13_506);   // 12.345 x 23 % = 2.839,35
        verifica(c, "0", "10.00", 1_235, 15_110);    // 12.345 x 10 % = 1.234,5 -> 1.235
    }

    @Test @DisplayName("Emprendedor inscrito y verificado: 10 % con o sin interruptor")
    void emprendedorInscritoVerificado() {
        var c = new Caso("EMPRENDEDOR", "10", "INSCRITO", true);
        verifica(c, "13", "10.00", 1_235, 15_110);
        verifica(c, "0", "10.00", 1_235, 15_110);
    }

    @Test @DisplayName("Emprendedor inscrito sin verificar paga como no inscrito mientras esté apagado")
    void emprendedorInscritoSinVerificar() {
        verifica(new Caso("EMPRENDEDOR", "10", "INSCRITO", false), "13", "23.00", 2_839, 13_506);
    }

    @Test @DisplayName("PyME 7,5 %: no inscrito 20,5 % apagado / 7,5 % encendido")
    void pyme() {
        var c = new Caso("PYME", "7.5", "NO_INSCRITO", false);
        verifica(c, "13", "20.50", 2_531, 13_814);   // 2.530,725
        verifica(c, "0", "7.50", 926, 15_419);       // 925,875
    }

    @Test @DisplayName("Plus 6 %: no inscrito 19 % apagado / 6 % encendido")
    void plus() {
        var c = new Caso("NEGOCIO_PLUS", "6", "NO_INSCRITO", false);
        verifica(c, "13", "19.00", 2_346, 13_999);   // 2.345,55
        verifica(c, "0", "6.00", 741, 15_604);       // 740,7
    }

    @Test @DisplayName("Fail-closed: si la fuente falla, no se calcula (no cae a solo el plan)")
    void fuenteFallaNoCalcula() {
        ComisionEfectivaService rota = mock(ComisionEfectivaService.class);
        when(rota.desglose(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.anyBoolean())).thenThrow(new IllegalStateException("config no disponible"));
        AggregatorService a = agg(new Caso("EMPRENDEDOR", "10", "NO_INSCRITO", false), rota);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> a.liquidar(EMP, PRODUCTO + ENVIO, ENVIO))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test @DisplayName("Retención ONVO (Modo B): la base es la misma que en la billetera (productos ₡12.345) y el % es el de la fuente")
    void retencionOnvoBaseTotal() {
        var c = new Caso("EMPRENDEDOR", "10", "NO_INSCRITO", false);
        ComisionEfectivaService fuente = ComisionTestSupport.conExtra("13");
        AggregatorService a = agg(c, fuente);
        PedidoRetencionOnvoRepository ret = mock(PedidoRetencionOnvoRepository.class);
        var r = new com.hotclick.model.PedidoRetencionOnvo();
        r.setFeePct(fuente.porcentajeEfectivo(empresa(c)));
        when(ret.findByPedidoId(500L)).thenReturn(Optional.of(r));
        a.setRetencionRepoParaTest(ret);
        Pedido p = new Pedido();
        p.setId(500L);
        Empresa e = new Empresa(); e.setId(EMP); p.setEmpresa(e);
        p.setCostoEnvio((int) ENVIO);
        p.setTotalPedido((int) (PRODUCTO + ENVIO));
        var l = a.liquidarPedido(p);
        assertThat(l.retenidoOnvo()).isTrue();
        assertThat(l.detalle().porcentaje()).isEqualByComparingTo("23.00");
        assertThat(l.detalle().resultado().totalComision()).isEqualTo(2_839);  // 12.345 x 23 % = 2.839,35 (igual que la billetera)
        assertThat(l.ajusteEnvio()).isEqualTo(920);                             // ONVO retiene 3.759 (23 % de 16.345): sobran 920
        assertThat(l.neto()).isEqualTo(13_506);                                 // igual que la rama billetera con envío
    }
}
