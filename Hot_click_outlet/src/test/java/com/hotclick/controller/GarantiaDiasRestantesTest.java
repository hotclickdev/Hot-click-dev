package com.hotclick.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("S-023: días restantes de garantía cuentan días totales, no solo el componente de días")
class GarantiaDiasRestantesTest {

    @Test
    @DisplayName("vencida hace 30 días (meses exactos) es negativa, no 0")
    void vencidaHaceMesExacto() {
        assertThat(GarantiaController.diasRestantes(LocalDate.of(2026, 12, 13), LocalDate.of(2026, 11, 13))).isEqualTo(-30);
    }

    @Test
    @DisplayName("garantía de 365 días entregada hoy tiene 365, no 0")
    void anioCompleto() {
        assertThat(GarantiaController.diasRestantes(LocalDate.of(2026, 12, 13), LocalDate.of(2027, 12, 13))).isEqualTo(365);
    }
}
