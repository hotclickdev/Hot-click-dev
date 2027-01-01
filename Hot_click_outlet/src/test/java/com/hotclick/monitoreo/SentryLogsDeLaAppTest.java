package com.hotclick.monitoreo;

import io.sentry.Breadcrumb;
import io.sentry.Hint;
import io.sentry.ITransportFactory;
import io.sentry.RequestDetails;
import io.sentry.Sentry;
import io.sentry.SentryEnvelope;
import io.sentry.SentryEnvelopeItem;
import io.sentry.SentryEvent;
import io.sentry.SentryLevel;
import io.sentry.SentryOptions;
import io.sentry.spring.boot.jakarta.SentryAutoConfiguration;
import io.sentry.spring.boot.jakarta.SentryLogbackAppenderAutoConfiguration;
import io.sentry.transport.ITransport;
import io.sentry.transport.RateLimiter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Los ERROR de la aplicación llegan a Sentry, con la configuración real (application.properties y logback-spring.xml).
 * El transporte es de prueba: nada sale a la red y el DSN es falso.
 */
@ExtendWith(OutputCaptureExtension.class)
class SentryLogsDeLaAppTest {

    private static final List<SentryEvent> ENVIADOS = new CopyOnWriteArrayList<>();
    /** El JSON tal como saldría por la red. */
    private static final List<String> CUERPOS = new CopyOnWriteArrayList<>();
    private static ConfigurableApplicationContext ctx;

    @TestConfiguration(proxyBeanMethods = false)
    @ImportAutoConfiguration({SentryAutoConfiguration.class, SentryLogbackAppenderAutoConfiguration.class})
    @Import(SentryRedaccionPii.class)
    static class App {
        @Bean
        ITransportFactory transporteDePrueba() {
            return SentryLogsDeLaAppTest::grabadora;
        }
    }

    private static ITransport grabadora(SentryOptions opciones, RequestDetails detalles) {
        return new ITransport() {
            @Override
            public void send(SentryEnvelope envelope, Hint hint) throws IOException {
                for (SentryEnvelopeItem item : envelope.getItems()) {
                    try {
                        SentryEvent evento = item.getEvent(opciones.getSerializer());
                        if (evento == null) continue;
                        ENVIADOS.add(evento);
                        CUERPOS.add(new String(item.getData(), StandardCharsets.UTF_8));
                    } catch (Exception e) {
                        throw new IOException(e);
                    }
                }
            }

            @Override
            public void flush(long timeoutMillis) {
                // Nada que vaciar: no hay red.
            }

            @Override
            public RateLimiter getRateLimiter() {
                return null;
            }

            @Override
            public void close(boolean isRestarting) {
                // Sin recursos que liberar.
            }

            @Override
            public void close() {
                // Sin recursos que liberar.
            }
        };
    }

    @BeforeAll
    static void arrancar() {
        ctx = new SpringApplicationBuilder(App.class)
                .web(WebApplicationType.NONE)
                .bannerMode(Banner.Mode.OFF)
                .run("--sentry.dsn=https://publica@sentry.invalid/1");
    }

    @AfterAll
    static void cerrar() {
        ctx.close();
        Sentry.close();
    }

    private static List<SentryEvent> conTexto(String marca) {
        return ENVIADOS.stream()
                .filter(e -> e.getMessage() != null && e.getMessage().getFormatted().contains(marca))
                .toList();
    }

    @Test
    void errorDeUnaLibreriaGeneraUnEvento() {
        LoggerFactory.getLogger("org.ejemplo.Libreria").error("marca-libreria");

        assertThat(conTexto("marca-libreria")).hasSize(1);
    }

    @Test
    void errorDeLaAppGeneraUnSoloEventoSinDuplicarLaConsola(CapturedOutput salida) {
        LoggerFactory.getLogger("com.hotclick.service.Ejemplo").error("marca-app");

        assertThat(conTexto("marca-app")).hasSize(1);
        assertThat(salida.getAll().split("marca-app", -1)).hasSize(2);
    }

    @Test
    void warnNoGeneraEventoYSoloQuedaComoRastro() {
        Logger log = LoggerFactory.getLogger("com.hotclick.service.Ejemplo");
        log.info("marca-info-previa");
        log.warn("marca-warn-previa de ana.rastro@correo.com");
        assertThat(conTexto("marca-warn-previa")).isEmpty();

        log.error("marca-con-rastro");

        assertThat(conTexto("marca-con-rastro")).singleElement().satisfies(e ->
                assertThat(e.getBreadcrumbs()).extracting(Breadcrumb::getMessage)
                        .contains("marca-warn-previa de [correo]")
                        .doesNotContain("marca-info-previa"));
    }

    @Test
    void loQueSalePorLaRedNoTraeDatosPersonalesNiSecretos() {
        String correo = "ana.log@correo.com";
        String cedula = "1-2345-6789";
        String telefono = "+506 8765-4321";
        String token = "eyJ" + "hbGc.eyJzdWIi.firma_de_prueba";
        String hash = "$2a" + "$10$" + "a".repeat(53);
        Logger log = LoggerFactory.getLogger("com.hotclick.service.Ejemplo");
        MDC.put("requestId", correo);
        try {
            log.warn("rastro de {}", telefono);
            log.error("marca-pii correo={} cedula {} tel {} token {}", correo, cedula, telefono, token,
                    new IllegalStateException("ERROR: null value\n  Detail: Failing row contains (7, Ana Prueba, "
                            + correo + ", " + hash + ")."));
        } finally {
            MDC.remove("requestId");
        }

        assertThat(conTexto("marca-pii")).hasSize(1);
        assertThat(CUERPOS.stream().filter(c -> c.contains("marca-pii")).toList()).singleElement().asString()
                .contains("[correo]", "[cedula]", "[telefono]", "[token]", "[redactado]")
                .doesNotContain(correo, cedula, "8765-4321", token, hash, "Ana Prueba");
    }

    @Test
    void excepcionDeBaseEnElHandlerNoLlegaConDatosPersonalesASentry() {
        String correo = "pii.sentry@correo.com";
        String cedula = "1-2345-6789";
        String telefono = "8765-4321";
        var ex = new org.springframework.dao.DataIntegrityViolationException(
                "marca-sentry-db could not execute statement",
                new java.sql.SQLException("ERROR: check constraint\n  Detail: Failing row contains (7, Ana Prueba, "
                        + cedula + ", " + correo + ", " + telefono + ")"));

        var res = new com.hotclick.config.GlobalExceptionHandler().handleGeneral(ex);

        assertThat(res.getStatusCode().value()).isEqualTo(500);
        var eventos = CUERPOS.stream()
                .filter(c -> c.contains("Unhandled exception [DataIntegrityViolationException]"))
                .toList();
        assertThat(eventos).singleElement().asString()
                .doesNotContain(correo, cedula, telefono, "Ana Prueba");
        // La excepción original (con su mensaje) no sale por ningún otro evento.
        assertThat(CUERPOS).noneMatch(c -> c.contains("marca-sentry-db"));
    }

    @Test
    void errorNoManejadoEnElHandlerEsUnSoloEvento() {
        new com.hotclick.config.GlobalExceptionHandler().handleGeneral(new RuntimeException("marca-no-manejada"));
        new com.hotclick.config.GlobalExceptionHandler().handleIllegalState(
                new IllegalStateException("marca-estado", new RuntimeException("causa")));

        // Por mensaje del evento: el segundo lleva el primero como rastro.
        assertThat(conTexto("marca-no-manejada")).hasSize(1);
        assertThat(conTexto("marca-estado")).hasSize(1);
    }

    @Test
    void elMismoErrorRepetidoSaleUnaVez() {
        Logger log = LoggerFactory.getLogger("com.hotclick.service.Ejemplo");
        for (int i = 0; i < 5; i++) log.error("marca-repetida");

        assertThat(conTexto("marca-repetida")).hasSize(1);
    }

    @Test
    void logErrorMasCaptureExceptionEsUnSoloEvento() {
        RuntimeException fallo = new RuntimeException("marca-excepcion");

        LoggerFactory.getLogger("com.hotclick.config.Ejemplo").error("marca-handler", fallo);
        Sentry.captureException(fallo);

        assertThat(CUERPOS.stream().filter(c -> c.contains("marca-excepcion"))).hasSize(1);
    }

    /** El par de CobroHuerfanoAlerta: log.error("[ALERTA-PAGO] {}") y captureMessage con el mismo texto. */
    @Test
    void alertaDePagoConLogYCaptureMessageEsUnSoloEvento() {
        String texto = "marca-alerta sin registro";

        LoggerFactory.getLogger("com.hotclick.monitoreo.Ejemplo").error("[ALERTA-PAGO] {}", texto);
        Sentry.captureMessage("[ALERTA-PAGO] " + texto, SentryLevel.ERROR);

        assertThat(conTexto("marca-alerta")).hasSize(1);
    }
}
