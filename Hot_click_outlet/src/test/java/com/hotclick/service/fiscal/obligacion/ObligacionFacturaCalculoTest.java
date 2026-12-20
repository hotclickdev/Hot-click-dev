package com.hotclick.service.fiscal.obligacion;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Obligación de factura: plazos de 2, 5, 10, 14 y 15 días y monto del recargo")
class ObligacionFacturaCalculoTest {

    private static final LocalDate ENTREGA = LocalDate.of(2027, 1, 10);

    @Test
    @DisplayName("La ventana va desde la entrega hasta el fin del segundo día")
    void ventanaDeDosDias() {
        assertThat(ObligacionFacturaCalculo.dentroDeVentana(ENTREGA, LocalDateTime.of(2027, 1, 10, 8, 0))).isTrue();
        assertThat(ObligacionFacturaCalculo.dentroDeVentana(ENTREGA, LocalDateTime.of(2027, 1, 12, 23, 59))).isTrue();
        assertThat(ObligacionFacturaCalculo.dentroDeVentana(ENTREGA, LocalDateTime.of(2027, 1, 13, 0, 0))).isFalse();
        assertThat(ObligacionFacturaCalculo.dentroDeVentana(ENTREGA, LocalDateTime.of(2027, 1, 9, 23, 0))).isFalse();
        assertThat(ObligacionFacturaCalculo.dentroDeVentana(null, LocalDateTime.of(2027, 1, 10, 8, 0))).isFalse();
    }

    @Test
    @DisplayName("El plazo del XML es de 15 días desde la solicitud")
    void plazoDeQuinceDias() {
        LocalDateTime sol = LocalDateTime.of(2027, 1, 11, 9, 30);
        LocalDateTime limite = ObligacionFacturaCalculo.fechaLimite(sol);
        assertThat(limite).isEqualTo(LocalDateTime.of(2027, 1, 26, 9, 30));
        assertThat(ObligacionFacturaCalculo.vencida(limite, limite.minusSeconds(1))).isFalse();
        assertThat(ObligacionFacturaCalculo.vencida(limite, limite)).isTrue();
    }

    @Test
    @DisplayName("Recordatorios en los días 5, 10 y 14; solo el más alto si hubo atraso")
    void recordatorios() {
        LocalDateTime sol = LocalDateTime.of(2027, 1, 11, 9, 0);
        assertThat(ObligacionFacturaCalculo.recordatorioDebido(sol, sol.plusDays(4))).isZero();
        assertThat(ObligacionFacturaCalculo.recordatorioDebido(sol, sol.plusDays(5))).isEqualTo(5);
        assertThat(ObligacionFacturaCalculo.recordatorioDebido(sol, sol.plusDays(9))).isEqualTo(5);
        assertThat(ObligacionFacturaCalculo.recordatorioDebido(sol, sol.plusDays(10))).isEqualTo(10);
        assertThat(ObligacionFacturaCalculo.recordatorioDebido(sol, sol.plusDays(14))).isEqualTo(14);
    }

    @Test
    @DisplayName("Recargo = 13 % del total del pedido, redondeado a colones; sin total no hay recargo")
    void recargo() {
        assertThat(ObligacionFacturaCalculo.recargo(10_000, new BigDecimal("13.00"))).isEqualTo(1_300);
        assertThat(ObligacionFacturaCalculo.recargo(12_345, new BigDecimal("13.00"))).isEqualTo(1_605);
        assertThat(ObligacionFacturaCalculo.recargo(0, new BigDecimal("13.00"))).isZero();
        assertThat(ObligacionFacturaCalculo.recargo(10_000, BigDecimal.ZERO)).isZero();
    }

    @Test
    @DisplayName("Suspensión a los 5 días del aviso y «a contactar» a los 10 de suspensión")
    void suspensionYContacto() {
        LocalDateTime aviso = LocalDateTime.of(2027, 2, 1, 6, 10);
        assertThat(ObligacionFacturaCalculo.toca(aviso, 5, aviso.plusDays(5).minusMinutes(1))).isFalse();
        assertThat(ObligacionFacturaCalculo.toca(aviso, 5, aviso.plusDays(5))).isTrue();
        assertThat(ObligacionFacturaCalculo.toca(null, 5, aviso)).isFalse();
        assertThat(ObligacionFacturaCalculo.toca(aviso, 10, aviso.plusDays(10))).isTrue();
    }
}
