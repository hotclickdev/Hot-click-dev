package com.hotclick.service.wallet;

import com.hotclick.service.wallet.AggregatorCommissionMath.RetencionSobreProductos;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * N-034 (dueño 2026-12-25): la comisión es SIEMPRE sobre el valor de los productos, sin el envío, en todos los
 * caminos. Cifras exactas con BigDecimal HALF_UP a colones enteros.
 */
@DisplayName("Comisión: una sola base (productos, sin envío) y una sola función")
class ComisionBaseProductosTest {

    private static BigDecimal p(String v) { return new BigDecimal(v); }

    @Test @DisplayName("baseProductos: total menos envío, acotado a [0, total]")
    void base() {
        assertThat(AggregatorCommissionMath.baseProductos(16_345, 4_000)).isEqualTo(12_345);
        assertThat(AggregatorCommissionMath.baseProductos(16_345, 0)).isEqualTo(16_345);
        assertThat(AggregatorCommissionMath.baseProductos(16_345, -50)).isEqualTo(16_345);
        assertThat(AggregatorCommissionMath.baseProductos(16_345, 99_999)).isZero();   // envío mayor que el total
        assertThat(AggregatorCommissionMath.baseProductos(-10, 5)).isZero();
    }

    @Test @DisplayName("Sin envío: no hay ajuste y la comisión es el % del total")
    void sinEnvio() {
        RetencionSobreProductos r = AggregatorCommissionMath.retencionSobreProductos(20_000, 0, p("10"));
        assertThat(r).isEqualTo(new RetencionSobreProductos(2_000, 2_000, 0));
    }

    @Test @DisplayName("Con envío, plan Emprendedor 10 %: 12.345 + 4.000 -> comisión 1.235, ONVO retiene 1.635, ajuste 400")
    void conEnvioEmprendedor() {
        RetencionSobreProductos r = AggregatorCommissionMath.retencionSobreProductos(16_345, 4_000, p("10.00"));
        assertThat(r.comision()).isEqualTo(1_235);      // 1.234,5 -> 1.235
        assertThat(r.retenidoOnvo()).isEqualTo(1_635);  // 1.634,5 -> 1.635
        assertThat(r.ajusteEnvio()).isEqualTo(400);
        assertThat(r.retenidoOnvo()).isEqualTo(r.comision() + r.ajusteEnvio());
    }

    @Test @DisplayName("No inscrito 23 %: 2.839 sobre productos, ONVO retiene 3.759, ajuste 920")
    void noInscrito() {
        RetencionSobreProductos r = AggregatorCommissionMath.retencionSobreProductos(16_345, 4_000, p("23.00"));
        assertThat(r).isEqualTo(new RetencionSobreProductos(2_839, 3_759, 920));
    }

    @Test @DisplayName("PyME 7,5 % y Plus 6 %")
    void pymeYPlus() {
        assertThat(AggregatorCommissionMath.retencionSobreProductos(16_345, 4_000, p("7.50")))
            .isEqualTo(new RetencionSobreProductos(926, 1_226, 300));   // 925,875 / 1.225,875
        assertThat(AggregatorCommissionMath.retencionSobreProductos(16_345, 4_000, p("6.00")))
            .isEqualTo(new RetencionSobreProductos(741, 981, 240));     // 740,7 / 980,7
    }

    @Test @DisplayName("Con descuento: el total ya viene con el descuento, la base es total - envío")
    void conDescuento() {
        // productos 12.345 con 2.000 de descuento = 10.345; envío 4.000; total 14.345
        RetencionSobreProductos r = AggregatorCommissionMath.retencionSobreProductos(14_345, 4_000, p("10"));
        assertThat(r).isEqualTo(new RetencionSobreProductos(1_035, 1_435, 400)); // 1.034,5 / 1.434,5
    }

    @Test @DisplayName("Con IVA incluido en el total: la base es productos con IVA (13 % incluido), sin envío")
    void conIva() {
        // 10.000 + 13 % IVA = 11.300 de productos; envío 2.260 (2.000 + IVA); total 13.560
        RetencionSobreProductos r = AggregatorCommissionMath.retencionSobreProductos(13_560, 2_260, p("10"));
        assertThat(r).isEqualTo(new RetencionSobreProductos(1_130, 1_356, 226));
    }

    @Test @DisplayName("Sin porcentaje, porcentaje cero o total cero: todo en cero")
    void bordes() {
        assertThat(AggregatorCommissionMath.retencionSobreProductos(16_345, 4_000, null).ajusteEnvio()).isZero();
        assertThat(AggregatorCommissionMath.retencionSobreProductos(16_345, 4_000, p("0")).comision()).isZero();
        assertThat(AggregatorCommissionMath.retencionSobreProductos(0, 0, p("10")).retenidoOnvo()).isZero();
    }

    @Test @DisplayName("Envío igual al total (F3b-010): la comisión es 0, pero ONVO retiene sobre todo y se ajusta")
    void envioIgualAlTotal() {
        RetencionSobreProductos r = AggregatorCommissionMath.retencionSobreProductos(16_345, 16_345, p("10"));
        assertThat(r.comision()).isZero();
        assertThat(r.ajusteEnvio()).isEqualTo(r.retenidoOnvo());
    }

    @Test @DisplayName("La retención y la billetera dan la misma comisión para el mismo pedido y %")
    void mismaComisionQueLaBilletera() {
        for (String pct : new String[] {"6.00", "7.50", "9.00", "10.00", "20.50", "23.00"}) {
            long billetera = AggregatorCommissionMath
                .calcular(AggregatorCommissionMath.baseProductos(16_345, 4_000), p(pct), false, 0, 4).totalComision();
            assertThat(AggregatorCommissionMath.retencionSobreProductos(16_345, 4_000, p(pct)).comision())
                .as("pct " + pct).isEqualTo(billetera);
        }
    }
}
