package com.hotclick.service.fiscal;

import java.math.BigDecimal;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Fuente de comisión real con el extra a no inscritos configurable (0 = solo el % del plan). */
public final class ComisionTestSupport {
    private ComisionTestSupport() {}

    public static ComisionEfectivaService conExtra(String extraPct) {
        ConfiguracionFiscalService c = mock(ConfiguracionFiscalService.class);
        when(c.reglas()).thenReturn(new ConfiguracionFiscalService.Reglas("SIMPLIFICADO", new BigDecimal(extraPct), 7, 20000, 0));
        return new ComisionEfectivaService(c);
    }

    public static ComisionEfectivaService sinExtra() { return conExtra("0"); }
}
