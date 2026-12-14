package com.hotclick.service.garantia;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("S-024: plazo efectivo = mayor entre la garantía del producto y el mínimo legal")
class GarantiaPlazoEfectivoTest {

    @Test
    void productoConMasDiasManda() {
        assertThat(GarantiaPlazo.plazoEfectivo(365, 40)).isEqualTo(365);
    }

    @Test
    void productoConMenosDiasUsaElMinimoLegal() {
        assertThat(GarantiaPlazo.plazoEfectivo(30, 40)).isEqualTo(40);
        assertThat(GarantiaPlazo.plazoEfectivo(0, 40)).isEqualTo(40);
    }
}
