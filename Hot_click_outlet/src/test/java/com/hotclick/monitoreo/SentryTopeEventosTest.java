package com.hotclick.monitoreo;

import io.sentry.SentryEvent;
import io.sentry.protocol.Message;
import io.sentry.protocol.SentryException;
import io.sentry.protocol.SentryStackFrame;
import io.sentry.protocol.SentryStackTrace;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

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
        for (int i = 0; i < SentryTopeEventos.POR_PUNTO_HORA; i++) {
            assertThat(enviar("a", "pago {}", "pago " + i)).isTrue();
        }
        assertThat(enviar("a", "pago {}", "pago 99")).isFalse();
        assertThat(enviar("b", "pago {}", "otro 99")).isTrue();
        ahora = ahora.plus(Duration.ofHours(1));
        assertThat(enviar("a", "pago {}", "pago 100")).isTrue();
    }

    @Test
    void unMismoPuntoDelCodigoTieneTopePorDia() {
        int enviados = 0;
        for (int hora = 0; hora < 5; hora++) {
            for (int i = 0; i < SentryTopeEventos.POR_PUNTO_HORA; i++) {
                if (enviar("a", "[ALERTA-PAGO] pago {}", "[ALERTA-PAGO] pago " + hora + "-" + i)) enviados++;
            }
            ahora = ahora.plus(Duration.ofHours(1));
        }
        assertThat(enviados).isEqualTo(SentryTopeEventos.POR_PUNTO_DIA);
        ahora = ahora.plus(Duration.ofDays(1));
        assertThat(enviar("a", "[ALERTA-PAGO] pago {}", "[ALERTA-PAGO] pago nuevo")).isTrue();
    }

    private void agotarElTotalDelDia() {
        for (int i = 0; i < SentryTopeEventos.TOTAL_DIA; i++) {
            assertThat(enviar("l" + i, "t", "texto " + i)).isTrue();
        }
    }

    @Test
    void conElTotalAgotadoUnPuntoNuevoPasaUnaSolaVez() {
        agotarElTotalDelDia();

        assertThat(enviar("nuevo", "fallo {}", "fallo 1")).isTrue();
        assertThat(enviar("nuevo", "fallo {}", "fallo 2")).isFalse();
        assertThat(enviar("l0", "t", "otra vez l0")).isFalse();
        ahora = ahora.plus(Duration.ofDays(1));
        assertThat(enviar("nuevo", "fallo {}", "fallo 3")).isTrue();
    }

    @Test
    void conElTotalAgotadoSoloPasanLasPlantillasQueEmpiezanPorAlerta() {
        assertThat(enviar("pagos", "[ALERTA-PAGO] {}", "[ALERTA-PAGO] uno")).isTrue();
        assertThat(enviar("ret", "[ALERTA-RETENCION] {}", "[ALERTA-RETENCION] uno")).isTrue();
        assertThat(enviar("eco", "eco {}", "eco uno")).isTrue();
        agotarElTotalDelDia();

        assertThat(enviar("pagos", "[ALERTA-PAGO] {}", "[ALERTA-PAGO] dos")).isTrue();
        assertThat(enviar("ret", "[ALERTA-RETENCION] {}", "[ALERTA-RETENCION] dos")).isTrue();
        assertThat(enviar("eco", "eco {}", "eco [ALERTA-PAGO] en un parametro")).isFalse();
    }

    @Test
    void avisoSinPlantillaQueSoloCambiaLaCantidadEsElMismoPunto() {
        agotarElTotalDelDia();

        assertThat(enviar(null, null, "3 pedidos pendientes")).isTrue();
        assertThat(enviar(null, null, "4 pedidos pendientes")).isFalse();
    }

    @Test
    void conElMapaDePuntosLlenoLosNuevosCompartenTope() {
        for (int i = 0; i < SentryTopeEventos.MAX_CLAVES; i++) {
            enviar("l" + i, "[ALERTA-PAGO] t", "[ALERTA-PAGO] texto " + i);
        }
        int enviados = 0;
        for (int i = 0; i < 100; i++) {
            if (enviar("extra" + i, "[ALERTA-PAGO] t", "[ALERTA-PAGO] extra " + i)) enviados++;
        }
        assertThat(enviados).isEqualTo(SentryTopeEventos.POR_PUNTO_HORA);
        assertThat(tope.textosRecordados()).isLessThanOrEqualTo(SentryTopeEventos.MAX_CLAVES);
    }

    private static SentryStackFrame frame(String modulo, int linea) {
        SentryStackFrame f = new SentryStackFrame();
        f.setModule(modulo);
        f.setLineno(linea);
        return f;
    }

    private boolean enviarErrorDeBase(String claseNuestra) {
        SentryException ex = new SentryException();
        ex.setType("ExcepcionSaneada");
        ex.setValue("DataIntegrityViolationException");
        // Sentry ordena de la llamada más externa al origen.
        ex.setStacktrace(new SentryStackTrace(List.of(
                frame(claseNuestra, 10), frame("org.springframework.orm.jpa.Traductor", 99))));
        SentryEvent e = new SentryEvent();
        e.setExceptions(List.of(ex));
        return tope.permitir(e);
    }

    @Test
    void dosErroresDeBaseDeOrigenesDistintosNoSeTapan() {
        assertThat(enviarErrorDeBase("com.hotclick.service.Productos")).isTrue();
        assertThat(enviarErrorDeBase("com.hotclick.service.Pedidos")).isTrue();
        assertThat(enviarErrorDeBase("com.hotclick.service.Pedidos")).isFalse();
    }

    @Test
    void olvidaLosTextosVencidos() {
        enviar("a", "x", "uno");
        enviar("b", "x", "dos");
        ahora = ahora.plus(SentryTopeEventos.VENTANA_REPETIDO);
        enviar("c", "x", "tres");

        assertThat(tope.textosRecordados()).isEqualTo(1);
    }

    @Test
    void unEventoSinTextoNiExcepcionNoSeFrena() {
        assertThat(tope.permitir(new SentryEvent())).isTrue();
        assertThat(tope.permitir(new SentryEvent())).isTrue();
    }
}
