package com.hotclick.monitoreo;

import io.sentry.SentryEvent;
import io.sentry.protocol.Message;
import io.sentry.protocol.SentryException;
import io.sentry.protocol.SentryStackFrame;

import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cuida el cupo gratuito de Sentry (5000 errores al mes). Tres frenos, en memoria y por instancia:
 * <ul>
 *   <li>el mismo texto (con su excepción) sale una vez por hora;</li>
 *   <li>un mismo punto del código (logger, plantilla y excepción) sale como mucho {@value #POR_PLANTILLA_HORA} veces por hora,
 *       aunque cambien los ids;</li>
 *   <li>el total del día (UTC) tiene tope; los {@code [ALERTA-PAGO]} no cuentan para ese total.</li>
 * </ul>
 * Lo descartado sigue en los logs del servidor.
 */
final class SentryTopeEventos {

    static final Duration VENTANA_REPETIDO = Duration.ofHours(1);
    static final int POR_PLANTILLA_HORA = 10;
    static final int TOTAL_DIA = 150;
    private static final int MAX_CLAVES = 500;
    private static final String ALERTA_PAGO = "[ALERTA-PAGO]";

    private final Clock clock;
    private final Map<String, Long> textos = recientes();
    private final Map<String, Ventana> puntos = recientes();
    private long dia;
    private int totalDelDia;

    private static final class Ventana {
        private long inicio;
        private int enviados;
    }

    SentryTopeEventos(Clock clock) {
        this.clock = clock;
    }

    synchronized boolean permitir(SentryEvent event) {
        Message m = event.getMessage();
        String texto = m == null ? null : (m.getFormatted() != null ? m.getFormatted() : m.getMessage());
        List<SentryException> excepciones = event.getExceptions() == null ? List.of() : event.getExceptions();
        if (texto == null && excepciones.isEmpty()) return true;

        StringBuilder firma = new StringBuilder();
        StringBuilder valores = new StringBuilder();
        for (SentryException e : excepciones) {
            firma.append('|').append(e.getType()).append(lugar(e));
            valores.append('|').append(e.getValue());
        }
        // Sin logger ni plantilla a propósito: un log.error y un captureMessage con el mismo texto son el mismo aviso.
        String claveTexto = texto + firma + valores;
        String plantilla = m != null && m.getMessage() != null ? m.getMessage() : texto;
        String clavePunto = event.getLogger() + "|" + plantilla + firma;

        long ahora = clock.millis();
        Long anterior = textos.get(claveTexto);
        if (anterior != null && ahora - anterior < VENTANA_REPETIDO.toMillis()) return false;

        Ventana v = puntos.computeIfAbsent(clavePunto, k -> new Ventana());
        if (ahora - v.inicio >= Duration.ofHours(1).toMillis()) {
            v.inicio = ahora;
            v.enviados = 0;
        }
        if (v.enviados >= POR_PLANTILLA_HORA) return false;

        long hoy = Math.floorDiv(ahora, Duration.ofDays(1).toMillis());
        if (hoy != dia) {
            dia = hoy;
            totalDelDia = 0;
        }
        boolean pago = texto != null && texto.contains(ALERTA_PAGO);
        if (!pago && totalDelDia >= TOTAL_DIA) return false;

        textos.put(claveTexto, ahora);
        v.enviados++;
        if (!pago) totalDelDia++;
        return true;
    }

    private static String lugar(SentryException e) {
        if (e.getStacktrace() == null || e.getStacktrace().getFrames() == null || e.getStacktrace().getFrames().isEmpty()) {
            return "";
        }
        List<SentryStackFrame> frames = e.getStacktrace().getFrames();
        SentryStackFrame origen = frames.get(frames.size() - 1);
        return "@" + origen.getModule() + ":" + origen.getLineno();
    }

    private static <V> Map<String, V> recientes() {
        return new LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > MAX_CLAVES;
            }
        };
    }
}
