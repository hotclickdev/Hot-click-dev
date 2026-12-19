package com.hotclick.service.email;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("FacturaEmailBuilder — comprobante electrónico emitido (comprador)")
class FacturaEmailBuilderTest {

    private static final String TOKEN = "d".repeat(64);

    private final FacturaEmailBuilder builder = new FacturaEmailBuilder();

    @BeforeEach
    void setUp() {
        EmailLayoutHelper layout = new EmailLayoutHelper();
        ReflectionTestUtils.setField(layout, "appUrl", "https://hotclick.test");
        ReflectionTestUtils.setField(builder, "layout", layout);
    }

    private static FacturaCorreoDatos datos(String tipo, String consecutivo, String nombre) {
        return new FacturaCorreoDatos(7L, "HC-2040", nombre, "sofia@ejemplo.test", TOKEN, "Tienda Luna", tipo, consecutivo,
            18_350, LocalDateTime.of(2026, 12, 19, 10, 30), false);
    }

    @Test
    @DisplayName("Asunto y cuerpo: documento, pedido, número de comprobante, fecha en español, total y un botón al seguimiento")
    void cuerpo() {
        FacturaCorreoDatos d = datos("factura electrónica", "00100001010000000123", "Sofía");

        assertThat(builder.asunto(d)).isEqualTo("Ya emitimos tu factura electrónica del pedido #HC-2040");
        String html = builder.build(d);
        assertThat(html)
            .contains("Hola, Sofía.")
            .contains("Hacienda aceptó tu factura electrónica de la compra de Tienda Luna.")
            .contains("#HC-2040")
            .contains("00100001010000000123")
            .contains("19 de diciembre de 2026")
            .contains("₡18.350")
            .contains("href=\"https://hotclick.test/seguimiento/" + TOKEN + "\"");
        assertThat(html.split("display:inline-block;padding:14px 28px", -1).length - 1).isEqualTo(1);
    }

    @Test
    @DisplayName("Tiquete sin consecutivo ni nombre: no deja filas ni saludo vacíos")
    void tiqueteMinimo() {
        FacturaCorreoDatos d = datos("tiquete electrónico", null, "");

        assertThat(builder.asunto(d)).isEqualTo("Ya emitimos tu tiquete electrónico del pedido #HC-2040");
        assertThat(builder.build(d)).contains("Hola. Hacienda aceptó tu tiquete").doesNotContain("Número de comprobante");
    }

    @Test
    @DisplayName("Nunca muestra la clave numérica ni promete un adjunto")
    void sinClaveNiAdjunto() {
        assertThat(builder.build(datos("factura electrónica", "00100001010000000123", "Sofía")))
            .doesNotContain("adjunto")
            .doesNotContain("clave numérica");
    }

    @Test
    @DisplayName("Escapa HTML en nombre, tienda, consecutivo y número de pedido")
    void escapaHtml() {
        FacturaCorreoDatos d = new FacturaCorreoDatos(7L, "HC-<1>", "<b>Ana</b>", "s@ejemplo.test", TOKEN,
            "<img src=x onerror=alert(1)>", "factura electrónica", "<i>9</i>", 1000, LocalDateTime.of(2026, 1, 2, 0, 0), false);

        assertThat(builder.build(d)).doesNotContain("<img src=x").doesNotContain("<b>Ana").doesNotContain("<i>9")
            .contains("&lt;img src=x").contains("HC-&lt;1&gt;");
    }
}
