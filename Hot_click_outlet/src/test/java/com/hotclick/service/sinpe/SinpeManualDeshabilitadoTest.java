package com.hotclick.service.sinpe;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SinpeManualDeshabilitadoTest {

    @Test
    void sinpeVaPorOnvo() {
        // P-01: SINPE ya no es manual; lo habilita ONVO (destino + plazo interno); la bandera sinpe-manual ya no existe.
        assertThatCode(() -> SinpeCheckoutService.exigirProveedorPermitido("SINPE")).doesNotThrowAnyException();
        assertThatThrownBy(() -> SinpeCheckoutService.exigirProveedorPermitido(null))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void soloEfectivoOSinpe_cualquierOtroProveedorSeRechaza() {
        for (String proveedor : new String[] {"TRANSFERENCIA", "SINPE_MOVIL", "ONVO", "OTRA_PASARELA", "", "  "}) {
            assertThatThrownBy(() -> SinpeCheckoutService.exigirProveedorPermitido(proveedor))
                .as(proveedor).isInstanceOf(IllegalStateException.class)
                .hasMessage(SinpeCheckoutService.MSG_SINPE_MANUAL);
        }
    }

    @Test
    void efectivoToleraMayusculasYEspacios() {
        assertThatCode(() -> SinpeCheckoutService.exigirProveedorPermitido(" efectivo ")).doesNotThrowAnyException();
    }

    @Test
    void efectivoSigueDisponible() {
        assertThatCode(() -> SinpeCheckoutService.exigirProveedorPermitido("EFECTIVO")).doesNotThrowAnyException();
    }

    @Test
    void efectivoWebApagadoSeRechaza() {
        assertThatThrownBy(() -> SinpeCheckoutService.exigirProveedorPermitido("EFECTIVO", false))
            .isInstanceOf(IllegalStateException.class).hasMessage(SinpeCheckoutService.MSG_EFECTIVO_SOLO_POS);
        assertThatThrownBy(() -> SinpeCheckoutService.exigirProveedorPermitido(" efectivo ", false))
            .isInstanceOf(IllegalStateException.class);
        assertThatCode(() -> SinpeCheckoutService.exigirProveedorPermitido("EFECTIVO", true)).doesNotThrowAnyException();
        assertThatThrownBy(() -> SinpeCheckoutService.exigirProveedorPermitido("OTRA_PASARELA", false))
            .isInstanceOf(IllegalStateException.class);
    }
}
