package com.hotclick.monitoreo;

import io.sentry.SentryEvent;
import io.sentry.protocol.Message;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class SentryTopeEventosTest {

    private Instant ahora = Instant.parse("2026-01-01T00:00:00Z");

    private final SentryTopeEventos tope = new SentryTopeEventos(new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return ahora;
        }
    });

    private boolean enviar(String logger, String plantilla, String texto) {
        SentryEvent e = new SentryEvent();
        Message m = new Message();
        m.setMessage(plantilla);
        m.setFormatted(texto);
        e.setMessage(m);
        e.setLogger(logger);
        return tope.permitir(e);
    }

    @Test
    void elMismoTextoVuelveASalirPasadaLaHora() {
        assertThat(enviar("a", "x {}", "x 1")).isTrue();
        assertThat(enviar("a", "x {}", "x 1")).isFalse();
        ahora = ahora.plus(SentryTopeEventos.VENTANA_REPETIDO);
        assertThat(enviar("a", "x {}", "x 1")).isTrue();
    }

    @Test
    void unMismoPuntoDelCodigoTieneTopePorHoraAunqueCambienLosIds() {
        for (int i = 0; i < SentryTopeEventos.POR_PLANTILLA_HORA; i++) {
            assertThat(enviar("a", "pago {}", "pago " + i)).isTrue();
        }
        assertThat(enviar("a", "pago {}", "pago 99")).isFalse();
        assertThat(enviar("b", "pago {}", "otro 99")).isTrue();
        ahora = ahora.plus(Duration.ofHours(1));
        assertThat(enviar("a", "pago {}", "pago 100")).isTrue();
    }

    @Test
    void elTotalDelDiaTieneTopeSalvoParaAlertasDePago() {
        for (int i = 0; i < SentryTopeEventos.TOTAL_DIA; i++) {
            assertThat(enviar("l" + i, "t", "texto " + i)).isTrue();
        }
        assertThat(enviar("nuevo", "t", "uno mas")).isFalse();
        assertThat(enviar("pagos", "[ALERTA-PAGO] {}", "[ALERTA-PAGO] cobro")).isTrue();
        ahora = ahora.plus(Duration.ofDays(1));
        assertThat(enviar("nuevo", "t", "uno mas")).isTrue();
    }

    @Test
    void unEventoSinTextoNiExcepcionNoSeFrena() {
        assertThat(tope.permitir(new SentryEvent())).isTrue();
        assertThat(tope.permitir(new SentryEvent())).isTrue();
    }
}
