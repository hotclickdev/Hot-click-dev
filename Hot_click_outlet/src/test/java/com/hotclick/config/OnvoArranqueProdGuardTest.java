package com.hotclick.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("C2 | en prod la app no arranca sin llave onvo_live_ (salvo opt-in de llave test)")
class OnvoArranqueProdGuardTest {

    private static MockEnvironment env(String... perfiles) {
        MockEnvironment e = new MockEnvironment();
        e.setActiveProfiles(perfiles);
        return OnvoArranqueProdGuardAcceso.conConfigBilling(e);
    }

    @Test
    void prodSinLlaveOConLlaveRaraNoArranca() {
        for (String k : new String[] {"", "sk_x", "onvo_test_k"}) {
            assertThatThrownBy(() -> new OnvoArranqueProdGuard(env("prod"), k, false).verificar())
                .isInstanceOf(IllegalStateException.class);
        }
        assertThatThrownBy(() -> new OnvoArranqueProdGuard(env("production"), "", true).verificar())
            .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("CRC: el precio se valida redondeado a colones enteros (0.4 redondea a 0 y no arranca; 0.5 y 12900.49 si)")
    void prodCrcValidaMontoRedondeado() {
        for (String malo : new String[] {"0.4", "0.49"}) {
            MockEnvironment e = env("prod");
            e.setProperty("hotclick.planes.moneda", "crc");
            e.setProperty("hotclick.planes.pyme.precio-mensual-usd", malo);
            assertThatThrownBy(() -> new OnvoArranqueProdGuard(e, "onvo_live_k", false).verificar())
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("PYME_PRECIO_MENSUAL_USD");
        }
        for (String bueno : new String[] {"0.5", "12900.49", "12900"}) {
            MockEnvironment e = env("prod");
            e.setProperty("hotclick.planes.moneda", "CRC");
            e.setProperty("hotclick.planes.pyme.precio-mensual-usd", bueno);
            assertThatCode(() -> new OnvoArranqueProdGuard(e, "onvo_live_k", false).verificar()).doesNotThrowAnyException();
        }
        // USD no se redondea: 0.4 sigue siendo un monto valido (> 0).
        MockEnvironment usd = env("prod");
        usd.setProperty("hotclick.planes.pyme.precio-mensual-usd", "0.4");
        assertThatCode(() -> new OnvoArranqueProdGuard(usd, "onvo_live_k", false).verificar()).doesNotThrowAnyException();
    }

    @Test
    void prodConLiveOOptInTestArranca() {
        assertThatCode(() -> new OnvoArranqueProdGuard(env("prod"), "onvo_live_k", false).verificar()).doesNotThrowAnyException();
        assertThatCode(() -> new OnvoArranqueProdGuard(env("prod"), "onvo_test_k", true).verificar()).doesNotThrowAnyException();
    }

    @Test
    void fueraDeProdNoExige() {
        assertThatCode(() -> new OnvoArranqueProdGuard(env("dev"), "", false).verificar()).doesNotThrowAnyException();
        assertThatCode(() -> new OnvoArranqueProdGuard(env(), "", false).verificar()).doesNotThrowAnyException();
    }

    private static final String[][] VARIABLES = {
        {"PLANES_MONEDA", "hotclick.planes.moneda"},
        {"EMPRENDEDOR_PRECIO_MENSUAL_USD", "hotclick.planes.emprendedor.precio-mensual-usd"},
        {"PYME_PRECIO_MENSUAL_USD", "hotclick.planes.pyme.precio-mensual-usd"},
        {"NEGOCIO_PLUS_PRECIO_MENSUAL_USD", "hotclick.planes.negocio-plus.precio-mensual-usd"},
        {"ONVO_PRICE_ID_PYME", "onvo.price-id.pyme"},
        {"ONVO_PRICE_ID_NEGOCIO_PLUS", "onvo.price-id.negocio-plus"},
    };

    @Test
    @DisplayName("prod: falta cualquiera de PLANES_MONEDA, *_PRECIO_MENSUAL_USD o ONVO_PRICE_ID_* → no arranca y nombra la variable")
    void prodSinConfigBillingNoArrancaYNombraLaVariable() {
        for (String[] v : VARIABLES) {
            for (String valor : new String[] {null, "", "   "}) {
                MockEnvironment e = envSin(v[1], valor);
                assertThatThrownBy(() -> new OnvoArranqueProdGuard(e, "onvo_live_k", false).verificar())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(v[0]);
            }
        }
    }

    /** Prod con toda la config salvo {@code propiedad}: ausente (valor null) o con el valor dado. */
    private static MockEnvironment envSin(String propiedad, String valor) {
        MockEnvironment e = new MockEnvironment();
        e.setActiveProfiles("prod");
        OnvoArranqueProdGuardAcceso.conConfigBillingExcepto(e, propiedad);
        if (valor != null) e.setProperty(propiedad, valor);
        return e;
    }

    @Test
    @DisplayName("prod: precio 0, negativo o mal escrito cuenta como faltante y se nombra la variable")
    void precioInvalidoNoArranca() {
        for (String malo : new String[] {"0", "-5", "abc", "0.00"}) {
            MockEnvironment e = env("prod");
            e.setProperty("hotclick.planes.pyme.precio-mensual-usd", malo);
            assertThatThrownBy(() -> new OnvoArranqueProdGuard(e, "onvo_live_k", false).verificar())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PYME_PRECIO_MENSUAL_USD");
        }
    }

    @Test
    @DisplayName("prod: PLANES_MONEDA que no es crc ni usd (tras trim y minúsculas) no arranca y nombra solo la variable")
    void monedaInvalidaNoArranca() {
        for (String mala : new String[] {"us", "usdd", "us$", "u s", "dólares", "12a", "usd1", "u-d", "ÚSD", "US\nD", "eur", "mxn"}) {
            MockEnvironment e = envSin("hotclick.planes.moneda", mala);
            assertThatThrownBy(() -> new OnvoArranqueProdGuard(e, "onvo_live_k", false).verificar())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PLANES_MONEDA")
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain("PYME_PRECIO").doesNotContain("ONVO_PRICE_ID")
                    .doesNotContain(mala.trim()));
        }
    }

    @Test
    @DisplayName("prod: PLANES_MONEDA válida arranca; mayúsculas y espacios se normalizan (usd, USD, ' crc ')")
    void monedaValidaArranca() {
        for (String buena : new String[] {"usd", "USD", " crc ", "Crc"}) {
            MockEnvironment e = envSin("hotclick.planes.moneda", buena);
            new OnvoArranqueProdGuard(e, "onvo_live_k", false).verificar();
        }
    }

    @Test
    @DisplayName("fuera de prod una moneda inválida no frena el arranque")
    void monedaInvalidaFueraDeProdNoFalla() {
        MockEnvironment e = envSin("hotclick.planes.moneda", "no-es-moneda");
        e.setActiveProfiles("dev");
        new OnvoArranqueProdGuard(e, "", false).verificar();
    }

    @Test
    @DisplayName("prod: si falta solo uno de los dos ONVO_PRICE_ID, el arranque falla nombrando solo ese")
    void faltaSoloUnPriceIdNombraSoloEse() {
        String[][] casos = {{"ONVO_PRICE_ID_PYME", "onvo.price-id.pyme", "ONVO_PRICE_ID_NEGOCIO_PLUS"},
                            {"ONVO_PRICE_ID_NEGOCIO_PLUS", "onvo.price-id.negocio-plus", "ONVO_PRICE_ID_PYME"}};
        for (String[] c : casos) {
            MockEnvironment e = envSin(c[1], null);
            assertThatThrownBy(() -> new OnvoArranqueProdGuard(e, "onvo_live_k", false).verificar())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(c[0])
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain(c[2]).doesNotContain("price_pyme_test").doesNotContain("price_plus_test"));
        }
    }

    @Test
    @DisplayName("prod: si faltan varias, el mensaje las nombra todas y no muestra ningún valor")
    void mensajeNombraTodasSinValores() {
        MockEnvironment e = new MockEnvironment();
        e.setActiveProfiles("prod");
        e.setProperty("hotclick.planes.pyme.precio-mensual-usd", "24.50");
        e.setProperty("onvo.price-id.pyme", "price_secreto_123");
        Logger logger = (Logger) LoggerFactory.getLogger(OnvoArranqueProdGuard.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThatThrownBy(() -> new OnvoArranqueProdGuard(e, "onvo_live_k", false).verificar())
                .isInstanceOf(IllegalStateException.class)
                .satisfies(ex -> {
                    assertThat(ex.getMessage()).contains("PLANES_MONEDA", "EMPRENDEDOR_PRECIO_MENSUAL_USD",
                        "NEGOCIO_PLUS_PRECIO_MENSUAL_USD", "ONVO_PRICE_ID_NEGOCIO_PLUS");
                    assertThat(ex.getMessage()).doesNotContain("PYME_PRECIO_MENSUAL_USD", "ONVO_PRICE_ID_PYME")
                        .doesNotContain("24.50").doesNotContain("price_secreto_123").doesNotContain("onvo_live_k");
                });
        } finally {
            logger.detachAppender(appender);
        }
        assertThat(appender.list).isNotEmpty().allSatisfy(ev ->
            assertThat(ev.getFormattedMessage()).doesNotContain("24.50").doesNotContain("price_secreto_123"));
    }

    @Test
    @DisplayName("fuera de prod no exige la configuración de billing")
    void fueraDeProdNoExigeConfigBilling() {
        MockEnvironment dev = new MockEnvironment();
        dev.setActiveProfiles("dev");
        assertThatCode(() -> new OnvoArranqueProdGuard(dev, "", false).verificar()).doesNotThrowAnyException();
    }
}
