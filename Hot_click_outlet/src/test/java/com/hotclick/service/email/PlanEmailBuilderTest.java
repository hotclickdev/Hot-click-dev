package com.hotclick.service.email;

import com.hotclick.service.email.PlanCorreoDatos.Tipo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("PlanEmailBuilder — prueba terminada y suspensión por impago (negocio)")
class PlanEmailBuilderTest {

    private final PlanEmailBuilder builder = new PlanEmailBuilder();

    @BeforeEach
    void setUp() {
        EmailLayoutHelper layout = new EmailLayoutHelper();
        ReflectionTestUtils.setField(layout, "appUrl", "https://hotclick.test");
        ReflectionTestUtils.setField(builder, "layout", layout);
    }

    private static PlanCorreoDatos datos(Tipo tipo, String tienda, int gracia) {
        return new PlanCorreoDatos(9L, tienda, "tienda@ejemplo.test", tipo, LocalDate.of(2026, 12, 19), gracia);
    }

    private static int botones(String html) {
        return html.split("display:inline-block;padding:14px 28px", -1).length - 1;
    }

    @Test
    @DisplayName("Prueba terminada: fecha, días de gracia, qué pasa si no paga y un botón a los planes")
    void pruebaTerminada() {
        PlanCorreoDatos d = datos(Tipo.PRUEBA_TERMINADA, "Tienda Luna", 8);

        assertThat(builder.asunto(d)).isEqualTo("Tu prueba gratis de HotClick terminó");
        String html = builder.build(d);
        assertThat(html)
            .contains("Hola, Tienda Luna.")
            .contains("Tu prueba gratis terminó el 19 de diciembre de 2026")
            .contains("durante 8 días de gracia")
            .contains("No borramos tus productos ni tus pedidos")
            .contains("href=\"https://hotclick.test/admin/billing/planes\"")
            .contains("Elegir mi plan");
        assertThat(botones(html)).isEqualTo(1);
    }

    @Test
    @DisplayName("Prueba terminada sin gracia: no promete días que no existen")
    void sinGracia() {
        assertThat(builder.build(datos(Tipo.PRUEBA_TERMINADA, "", 0)))
            .contains("Hola. Tu prueba")
            .doesNotContain("días de gracia");
    }

    @Test
    @DisplayName("Suspendida por impago: fecha, no vende, no se borra nada, se reactiva al pagar")
    void suspendido() {
        PlanCorreoDatos d = datos(Tipo.SUSPENDIDO_IMPAGO, "Tienda Luna", 0);

        assertThat(builder.asunto(d)).isEqualTo("Tu tienda en HotClick está suspendida por falta de pago");
        String html = builder.build(d);
        assertThat(html)
            .contains("Suspendimos tu tienda el 19 de diciembre de 2026")
            .contains("no aparece en el catálogo ni recibe ventas")
            .contains("No borramos nada")
            .contains("se reactiva sola")
            .contains("Pagar mi plan");
        assertThat(botones(html)).isEqualTo(1);
    }

    @Test
    @DisplayName("Escapa HTML en el nombre de la tienda y no trae datos de tarjeta ni de compradores")
    void escapaYSinDatosSensibles() {
        for (Tipo t : Tipo.values()) {
            String html = builder.build(datos(t, "<img src=x onerror=alert(1)>", 8));
            assertThat(html).doesNotContain("<img src=x").contains("&lt;img src=x")
                .doesNotContain("tarjeta").doesNotContain("tienda@ejemplo.test");
        }
    }
}
