package com.hotclick.service.email;

import com.hotclick.service.email.CancelacionCorreoDatos.Quien;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("CancelacionEmailBuilder — pedido cancelado por la tienda o por HotClick (comprador y negocio)")
class CancelacionEmailBuilderTest {

    private static final String TOKEN = "c".repeat(64);

    private final CancelacionEmailBuilder builder = new CancelacionEmailBuilder();

    @BeforeEach
    void setUp() {
        EmailLayoutHelper layout = new EmailLayoutHelper();
        ReflectionTestUtils.setField(layout, "appUrl", "https://hotclick.test");
        ReflectionTestUtils.setField(builder, "layout", layout);
    }

    private static CancelacionCorreoDatos datos(Quien quien, String motivo, boolean conCobro) {
        return new CancelacionCorreoDatos(31L, "HC-2040", "Sofía", "sofia@ejemplo.test", TOKEN, "Tienda Luna",
            "tienda@ejemplo.test", 18_350, quien, motivo, conCobro, false);
    }

    private static int botones(String html) {
        return html.split("display:inline-block;padding:14px 28px", -1).length - 1;
    }

    @Test
    @DisplayName("Comprador, cancela la tienda: asunto, quién canceló, monto, motivo, sin cobro y un solo botón al seguimiento")
    void compradorCancelaTienda() {
        CancelacionCorreoDatos d = datos(Quien.TIENDA, "Nos quedamos sin stock.", false);

        assertThat(builder.asuntoComprador(d)).isEqualTo("Tienda Luna canceló tu pedido #HC-2040");
        String html = builder.buildComprador(d);
        assertThat(html)
            .contains("Hola, Sofía.")
            .contains("Tienda Luna canceló tu pedido #HC-2040 por ₡18.350.")
            .contains("Motivo")
            .contains("Nos quedamos sin stock.")
            .contains("No se te hizo ningún cobro.")
            .contains("href=\"https://hotclick.test/seguimiento/" + TOKEN + "\"");
        assertThat(botones(html)).isEqualTo(1);
    }

    @Test
    @DisplayName("Comprador, cancela HotClick, ya pagado: lo dice y explica que el reembolso se gestiona aparte")
    void compradorCancelaHotclickConCobro() {
        CancelacionCorreoDatos d = datos(Quien.HOTCLICK, null, true);

        assertThat(builder.asuntoComprador(d)).isEqualTo("HotClick canceló tu pedido #HC-2040");
        assertThat(builder.buildComprador(d))
            .contains("HotClick canceló tu pedido")
            .contains("el reembolso se gestiona aparte")
            .doesNotContain("No se te hizo ningún cobro")
            .doesNotContain("Motivo");
    }

    @Test
    @DisplayName("Sin nombre ni tienda: saludo y texto sin huecos")
    void sinNombres() {
        CancelacionCorreoDatos d = new CancelacionCorreoDatos(31L, "HC-2040", "", "s@ejemplo.test", TOKEN, "", "t@ejemplo.test",
            null, Quien.TIENDA, null, false, false);

        assertThat(builder.asuntoComprador(d)).isEqualTo("La tienda canceló tu pedido #HC-2040");
        assertThat(builder.buildComprador(d)).contains("Hola. la tienda canceló tu pedido #HC-2040.");
    }

    @Test
    @DisplayName("Negocio, cancela su tienda sin cobro: confirmación, monto y saldo sin cambios")
    void negocioCancelaTienda() {
        CancelacionCorreoDatos d = datos(Quien.TIENDA, "Pedido duplicado.", false);

        assertThat(builder.asuntoNegocio(d)).isEqualTo("Cancelaste el pedido #HC-2040");
        assertThat(builder.buildNegocio(d))
            .contains("Hola, Tienda Luna.")
            .contains("Cancelaste el pedido #HC-2040.")
            .contains("₡18.350")
            .contains("Pedido duplicado.")
            .contains("no cambia tu saldo")
            .contains("href=\"https://hotclick.test/admin/pedidos\"");
    }

    @Test
    @DisplayName("Negocio, cancela HotClick con cobro: lo dice y avisa que no se acredita")
    void negocioCancelaHotclickConCobro() {
        CancelacionCorreoDatos d = datos(Quien.HOTCLICK, null, true);

        assertThat(builder.asuntoNegocio(d)).isEqualTo("HotClick canceló el pedido #HC-2040 de tu tienda");
        assertThat(builder.buildNegocio(d))
            .contains("HotClick canceló el pedido #HC-2040.")
            .contains("esta venta no se acredita a tu saldo");
    }

    @Test
    @DisplayName("Escapa HTML en motivo, tienda, nombre y número de pedido (ambos correos)")
    void escapaHtml() {
        CancelacionCorreoDatos d = new CancelacionCorreoDatos(31L, "HC-<1>", "<b>Ana</b>", "s@ejemplo.test", TOKEN,
            "<img src=x onerror=alert(1)>", "t@ejemplo.test", 1000, Quien.TIENDA, "<script>alert(1)</script>", false, false);

        for (String html : new String[] {builder.buildComprador(d), builder.buildNegocio(d)}) {
            assertThat(html).doesNotContain("<script>").doesNotContain("<img src=x").doesNotContain("<b>Ana")
                .contains("&lt;script&gt;").contains("HC-&lt;1&gt;");
        }
    }

    @Test
    @DisplayName("El asunto no deja saltos de línea del nombre de la tienda")
    void asuntoSinSaltos() {
        CancelacionCorreoDatos d = new CancelacionCorreoDatos(31L, "HC-1", "", "s@ejemplo.test", TOKEN, "Tienda\r\nBcc: x",
            "t@ejemplo.test", 1000, Quien.TIENDA, null, false, false);

        assertThat(builder.asuntoComprador(d)).doesNotContain("\r").doesNotContain("\n");
    }

    @Test
    @DisplayName("El correo al negocio no lleva nombre, correo ni enlace de seguimiento del comprador")
    void negocioSinDatosDelComprador() {
        assertThat(builder.buildNegocio(datos(Quien.TIENDA, "Motivo.", true)))
            .doesNotContain("Sofía")
            .doesNotContain("sofia@ejemplo.test")
            .doesNotContain("/seguimiento/")
            .doesNotContain(TOKEN);
    }
}
