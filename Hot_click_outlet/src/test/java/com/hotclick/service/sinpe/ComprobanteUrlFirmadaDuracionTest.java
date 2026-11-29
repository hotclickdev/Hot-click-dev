package com.hotclick.service.sinpe;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ComprobanteUrlFirmadaDuracionTest {

    @Test
    void laDuracionQuedaEntreUnSegundoYQuinceMinutos() {
        assertThat(SinpeComprobanteService.duracionUrlFirmada(300)).isEqualTo(300);
        assertThat(SinpeComprobanteService.duracionUrlFirmada(0)).isEqualTo(1);
        assertThat(SinpeComprobanteService.duracionUrlFirmada(-5)).isEqualTo(1);
        assertThat(SinpeComprobanteService.duracionUrlFirmada(86_400)).isEqualTo(900);
    }
}
