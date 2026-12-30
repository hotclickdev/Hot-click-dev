package com.hotclick.service.email;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ComisionEmailBuilder — verificación fiscal y efecto en la comisión (negocio)")
class ComisionEmailBuilderTest {

    private final ComisionEmailBuilder builder = new ComisionEmailBuilder();

    @BeforeEach
    void setUp() {
        EmailLayoutHelper layout = new EmailLayoutHelper();
        ReflectionTestUtils.setField(layout, "appUrl", "https://hotclick.test");
        ReflectionTestUtils.setField(builder, "layout", layout);
    }

    private static ComisionCorreoDatos datos(boolean aprobada, String antes, String despues, String motivo) {
        return new ComisionCorreoDatos(9L, "Tienda Luna", "tienda@ejemplo.test", aprobada,
            new BigDecimal(antes), new BigDecimal(despues), motivo);
    }

    private static int botones(String html) {
        return html.split("display:inline-block;padding:14px 28px", -1).length - 1;
    }

    @Test
    @DisplayName("Aprobada: asunto con la comisión nueva, antes y ahora, aclara que lo ya cobrado no cambia")
    void aprobada() {
        ComisionCorreoDatos d = datos(true, "23.00", "10.00", null);

        assertThat(builder.asunto(d)).isEqualTo("Verificamos tu facturación: tu comisión baja a 10 %");
        String html = builder.build(d);
        assertThat(html)
            .contains("Hola, Tienda Luna.")
            .contains("Comisión antes").contains("23 %")
            .contains("Comisión ahora").contains("10 %")
            .contains("no cambian")
            .contains("href=\"https://hotclick.test/admin/configuracion\"");
        assertThat(botones(html)).isEqualTo(1);
    }

    @Test
    @DisplayName("Rechazada: dice que la comisión no cambia, muestra el motivo y cómo corregir")
    void rechazada() {
        ComisionCorreoDatos d = datos(false, "23.00", "23.00", "La cédula no coincide con Hacienda.");

        assertThat(builder.asunto(d)).isEqualTo("No pudimos verificar tu inscripción en Hacienda");
        assertThat(builder.build(d))
            .contains("Tu comisión no cambia")
            .contains("La cédula no coincide con Hacienda.")
            .contains("sigue en 23 %")
            .contains("Revisar mis datos fiscales");
    }

    @Test
    @DisplayName("Formato del porcentaje: sin ceros de más y con coma decimal")
    void formatoPorcentaje() {
        assertThat(ComisionEmailBuilder.pct(new BigDecimal("23.00"))).isEqualTo("23 %");
        assertThat(ComisionEmailBuilder.pct(new BigDecimal("10.50"))).isEqualTo("10,5 %");
        assertThat(ComisionEmailBuilder.pct(new BigDecimal("100"))).isEqualTo("100 %");
        assertThat(ComisionEmailBuilder.pct(null)).isEmpty();
    }

    @Test
    @DisplayName("Solo hay aviso si cambia algo: aprobar sin cambio de comisión no avisa; rechazar sí")
    void cambiaAlgo() {
        assertThat(datos(true, "10.00", "10.00", null).cambiaAlgo()).isFalse();
        assertThat(datos(true, "23.00", "10.00", null).cambiaAlgo()).isTrue();
        assertThat(datos(false, "23.00", "23.00", null).cambiaAlgo()).isTrue();
    }

    @Test
    @DisplayName("Escapa HTML en tienda y motivo; no lleva cédula ni correo de facturación")
    void escapaHtml() {
        ComisionCorreoDatos d = new ComisionCorreoDatos(9L, "<img src=x onerror=alert(1)>", "t@ejemplo.test", false,
            new BigDecimal("23"), new BigDecimal("23"), "<script>alert(1)</script>");

        assertThat(builder.build(d)).doesNotContain("<script>").doesNotContain("<img src=x")
            .contains("&lt;script&gt;").doesNotContain("t@ejemplo.test");
    }
}
