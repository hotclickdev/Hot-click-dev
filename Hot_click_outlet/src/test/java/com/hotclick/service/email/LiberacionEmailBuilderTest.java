package com.hotclick.service.email;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("LiberacionEmailBuilder — dinero liberado al negocio")
class LiberacionEmailBuilderTest {

    private final LiberacionEmailBuilder builder = new LiberacionEmailBuilder();

    @BeforeEach
    void setUp() {
        EmailLayoutHelper layout = new EmailLayoutHelper();
        ReflectionTestUtils.setField(layout, "appUrl", "https://hotclick.test");
        ReflectionTestUtils.setField(builder, "layout", layout);
    }

    private static LiberacionCorreoDatos datos(String tienda, long monto) {
        return new LiberacionCorreoDatos(31L, "HC-2040", tienda, "tienda@ejemplo.test", monto, false);
    }

    @Test
    @DisplayName("Asunto con pedido y monto neto en colones")
    void asunto() {
        assertThat(builder.asunto(datos("Tienda Luna", 18_350))).isEqualTo("El comprador confirmó el pedido #HC-2040: liberamos ₡18.350");
    }

    @Test
    @DisplayName("Cuerpo: saludo al negocio, monto neto, aclaración de comisión y botón a Mi dinero")
    void cuerpo() {
        assertThat(builder.build(datos("Tienda Luna", 18_350)))
            .contains("Hola, Tienda Luna.")
            .contains("El comprador confirmó que recibió el pedido #HC-2040.")
            .contains("Acreditado a tu saldo")
            .contains("₡18.350")
            .contains("ya descontada la comisión de HotClick")
            .contains("href=\"https://hotclick.test/admin\"")
            .contains("Ver Mi dinero");
    }

    @Test
    @DisplayName("Sin nombre de tienda, saludo sin huecos")
    void sinTienda() {
        assertThat(builder.build(datos("", 1000))).contains("Hola. El comprador confirmó");
    }

    @Test
    @DisplayName("Escapa HTML en el nombre de la tienda y en el número de pedido")
    void escapaHtml() {
        String html = builder.build(new LiberacionCorreoDatos(31L, "HC-<1>", "<img src=x onerror=alert(1)>", "t@ejemplo.test", 1000, false));
        assertThat(html).doesNotContain("<img src=x").contains("&lt;img src=x")
            .doesNotContain("HC-<1>").contains("HC-&lt;1&gt;");
    }

    @Test
    @DisplayName("No lleva datos del comprador ni enlace de seguimiento con token")
    void sinDatosDelComprador() {
        assertThat(builder.build(datos("Tienda Luna", 1000)))
            .doesNotContain("/seguimiento/")
            .doesNotContain("tienda@ejemplo.test");
    }
}
