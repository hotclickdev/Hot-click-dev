package com.hotclick.service.fiscal;

import com.hotclick.model.Empresa;
import com.hotclick.model.Plan;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Recargo por factura incumplida: el interruptor decide si se cobra el +13 por adelantado")
class ComisionEfectivaRecargoFacturaTest {

    private static Empresa noInscrita() {
        Plan plan = new Plan();
        plan.setComisionPorcentaje(new BigDecimal("10"));
        Empresa e = new Empresa();
        e.setPlan(plan);
        e.setSituacionFiscal("NO_INSCRITO");
        return e;
    }

    private static ConfiguracionFiscalService config(boolean recargoNuevo) {
        ConfiguracionFiscalService c = mock(ConfiguracionFiscalService.class);
        when(c.reglas()).thenReturn(new ConfiguracionFiscalService.Reglas("SIMPLIFICADO", new BigDecimal("13.00"), 7, 20000, 0));
        when(c.facturaRecargoActivo()).thenReturn(recargoNuevo);
        return c;
    }

    @Test
    @DisplayName("Interruptor apagado: comportamiento actual, 10 + 13 = 23")
    void apagadoNoCambiaNada() {
        var d = new ComisionEfectivaService(config(false)).paraEmpresa(noInscrita());
        assertThat(d.efectivaPct()).isEqualByComparingTo("23.00");
        assertThat(d.extraPct()).isEqualByComparingTo("13.00");
    }

    @Test
    @DisplayName("Interruptor encendido: solo la comisión normal del plan")
    void encendidoCobraSoloElPlan() {
        var d = new ComisionEfectivaService(config(true)).paraEmpresa(noInscrita());
        assertThat(d.efectivaPct()).isEqualByComparingTo("10.00");
        assertThat(d.extraPct()).isEqualByComparingTo("0.00");
    }
}
