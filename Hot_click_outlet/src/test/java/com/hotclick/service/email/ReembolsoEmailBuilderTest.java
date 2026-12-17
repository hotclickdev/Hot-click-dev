package com.hotclick.service.email;

import com.hotclick.service.email.ReembolsoCorreoDatos.Medio;
import com.hotclick.service.email.ReembolsoCorreoDatos.Motivo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ReembolsoEmailBuilder — correos de reembolso al comprador y al negocio")
class ReembolsoEmailBuilderTest {

    private static final String TOKEN = "a".repeat(64);

    private final ReembolsoEmailBuilder builder = new ReembolsoEmailBuilder();

    @BeforeEach
    void setUp() {
        EmailLayoutHelper layout = new EmailLayoutHelper();
        ReflectionTestUtils.setField(layout, "appUrl", "https://hotclick.test");
        ReflectionTestUtils.setField(builder, "layout", layout);
    }

    private static ReembolsoCorreoDatos datos(Medio medio, Motivo motivo, int devuelto, int pagado, boolean revertida) {
        return new ReembolsoCorreoDatos(70L, "HC-1052", "Andrea", "andrea@ejemplo.test", TOKEN,
            "Tienda Sol", "tienda@ejemplo.test", devuelto, pagado, medio, motivo, revertida, false);
    }

    @Test
    @DisplayName("Tarjeta: asunto con monto y pedido, texto de respaldo sin últimos 4, plazo honesto y botón al seguimiento con token")
    void compradorTarjeta() {
        ReembolsoCorreoDatos d = datos(Medio.TARJETA, Motivo.CANCELACION, 15000, 15000, true);

        assertThat(builder.asuntoCompradorConfirmado(d)).isEqualTo("Te devolvimos ₡15.000 de tu pedido #HC-1052");
        String html = builder.buildCompradorConfirmado(d);

        assertThat(html)
            .contains("Hola, Andrea.")
            .contains("₡15.000")
            .contains("#HC-1052")
            .contains("La tarjeta con la que pagaste")
            .contains("depende de tu banco; normalmente son unos días")
            .contains("Tu pedido quedó cancelado y no se te va a cobrar nada más.")
            .contains("href=\"https://hotclick.test/seguimiento/" + TOKEN + "\"")
            .contains("Ver mi pedido")
            .doesNotContain("reembolso parcial");
    }

    @Test
    @DisplayName("Sin token válido el botón cae a «Mis pedidos»")
    void sinTokenValido() {
        ReembolsoCorreoDatos d = new ReembolsoCorreoDatos(70L, "HC-1", "Andrea", "a@ejemplo.test", null,
            "T", "t@ejemplo.test", 1000, 1000, Medio.TARJETA, Motivo.OTRO, false, false);
        assertThat(builder.buildCompradorConfirmado(d)).contains("href=\"https://hotclick.test/mis-pedidos\"");
    }

    @Test
    @DisplayName("SINPE confirmado: asunto y texto propios del medio")
    void compradorSinpe() {
        ReembolsoCorreoDatos d = datos(Medio.SINPE, Motivo.OTRO, 15000, 15000, false);

        assertThat(builder.asuntoCompradorConfirmado(d)).isEqualTo("Ya te devolvimos tu pago por SINPE del pedido #HC-1052");
        assertThat(builder.buildCompradorConfirmado(d))
            .contains("La cuenta de SINPE Móvil desde la que pagaste")
            .contains("a pedido de la tienda o de HotClick");
    }

    @Test
    @DisplayName("Los tres motivos dan tres textos distintos")
    void tresMotivos() {
        String cancel = builder.buildCompradorConfirmado(datos(Medio.TARJETA, Motivo.CANCELACION, 1000, 1000, false));
        String sobre = builder.buildCompradorConfirmado(datos(Medio.TARJETA, Motivo.SOBREVENTA, 1000, 1000, false));
        String otro = builder.buildCompradorConfirmado(datos(Medio.TARJETA, Motivo.OTRO, 1000, 1000, false));

        assertThat(cancel).contains("Tu pedido quedó cancelado y no se te va a cobrar nada más.");
        assertThat(sobre).contains("el producto se agotó justo antes de confirmar tu pedido");
        assertThat(otro).contains("a pedido de la tienda o de HotClick");
        assertThat(sobre).doesNotContain("no se te va a cobrar nada más");
        assertThat(otro).doesNotContain("se agotó");
    }

    @Test
    @DisplayName("Reembolso parcial: dice cuánto pagó y cuánto se devuelve")
    void parcial() {
        ReembolsoCorreoDatos d = datos(Medio.TARJETA, Motivo.SOBREVENTA, 4000, 10000, false);
        assertThat(d.esParcial()).isTrue();
        assertThat(builder.buildCompradorConfirmado(d))
            .contains("Es un reembolso parcial: de ₡10.000 que pagaste, te devolvemos ₡4.000.");
    }

    @Test
    @DisplayName("SINPE en gestión manual: explica que lo hace ONVO a mano y que se le escribe de nuevo")
    void sinpeEnProceso() {
        ReembolsoCorreoDatos d = datos(Medio.SINPE, Motivo.OTRO, 15000, 15000, false);

        assertThat(builder.asuntoCompradorSinpeEnProceso(d)).isEqualTo("Estamos gestionando tu reembolso del pedido #HC-1052");
        assertThat(builder.buildCompradorSinpeEnProceso(d))
            .contains("Ya pedimos el reembolso de <strong>₡15.000</strong>")
            .contains("la devolución la hace ONVO a mano")
            .contains("Te escribimos de nuevo apenas esté lista.")
            .contains("depende de tu banco");
    }

    @Test
    @DisplayName("Negocio, venta ya acreditada: dice que se revirtió del saldo y que lo liquidado se descuenta después")
    void negocioConCredito() {
        ReembolsoCorreoDatos d = datos(Medio.TARJETA, Motivo.CANCELACION, 15000, 15000, true);

        assertThat(builder.asuntoNegocio(d)).isEqualTo("Se reembolsó el pedido #HC-1052 al comprador");
        assertThat(builder.buildNegocio(d))
            .contains("Hola, Tienda Sol.")
            .contains("#HC-1052")
            .contains("₡15.000")
            .contains("Revertimos de tu saldo lo que se te había acreditado por esa venta")
            .contains("se descuenta de tu próxima liquidación")
            .contains("href=\"https://hotclick.test/admin\"")
            .doesNotContain("tu saldo no cambia");
    }

    @Test
    @DisplayName("Negocio, venta sin acreditar: dice que su saldo no cambia")
    void negocioSinCredito() {
        String html = builder.buildNegocio(datos(Medio.TARJETA, Motivo.CANCELACION, 15000, 15000, false));
        assertThat(html)
            .contains("todavía no se había acreditado a tu saldo, así que tu saldo no cambia")
            .doesNotContain("Revertimos de tu saldo");
    }

    @Test
    @DisplayName("El correo al negocio no lleva nombre ni correo del comprador; el del comprador no lleva el correo del negocio")
    void sinFugaDeDatos() {
        ReembolsoCorreoDatos d = datos(Medio.TARJETA, Motivo.CANCELACION, 15000, 15000, true);
        assertThat(builder.buildNegocio(d)).doesNotContain("Andrea").doesNotContain("andrea@ejemplo.test").doesNotContain(TOKEN);
        assertThat(builder.buildCompradorConfirmado(d)).doesNotContain("tienda@ejemplo.test");
    }

    @Test
    @DisplayName("Escapa HTML en el nombre del comprador y en el nombre del negocio")
    void escapaHtml() {
        ReembolsoCorreoDatos d = new ReembolsoCorreoDatos(70L, "HC-<1>", "<script>alert(1)</script>", "a@ejemplo.test", TOKEN,
            "<img src=x onerror=alert(1)>", "t@ejemplo.test", 1000, 1000, Medio.TARJETA, Motivo.OTRO, true, false);

        String comprador = builder.buildCompradorConfirmado(d);
        String sinpe = builder.buildCompradorSinpeEnProceso(d);
        String negocio = builder.buildNegocio(d);

        assertThat(comprador).doesNotContain("<script>alert(1)</script>").contains("&lt;script&gt;");
        assertThat(sinpe).doesNotContain("<script>alert(1)</script>");
        assertThat(negocio).doesNotContain("<img src=x").contains("&lt;img src=x");
        assertThat(comprador).doesNotContain("HC-<1>").contains("HC-&lt;1&gt;");
    }

    @Test
    @DisplayName("Sin nombre, el saludo no deja huecos")
    void sinNombre() {
        ReembolsoCorreoDatos d = new ReembolsoCorreoDatos(70L, "HC-1", "", "a@ejemplo.test", TOKEN,
            "", "t@ejemplo.test", 1000, 1000, Medio.TARJETA, Motivo.OTRO, false, false);
        assertThat(builder.buildCompradorConfirmado(d)).contains("Hola. Hicimos el reembolso");
        assertThat(builder.buildNegocio(d)).contains("Hola. El pedido #HC-1");
    }
}
