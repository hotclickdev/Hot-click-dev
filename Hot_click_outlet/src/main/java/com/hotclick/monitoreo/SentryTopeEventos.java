package com.hotclick.monitoreo;

import io.sentry.SentryEvent;
import io.sentry.protocol.Message;
import io.sentry.protocol.SentryException;
import io.sentry.protocol.SentryStackFrame;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Cuida el cupo gratuito de Sentry (5000 errores al mes), en memoria y por instancia:
 * <ul>
 *   <li>el mismo texto (con su excepción) sale una vez por hora;</li>
 *   <li>un mismo punto del código (logger, plantilla y excepción) sale como mucho {@value #POR_PUNTO_HORA} veces por hora
 *       y {@value #POR_PUNTO_DIA} por día, aunque cambien los ids;</li>
 *   <li>el total del día (UTC) tiene tope, pero no frena el primer evento de un punto nuevo ni las plantillas que
 *       empiezan por {@code [ALERTA-}.</li>
 * </ul>
 * Lo descartado sigue en los logs del servidor.
 */
final class SentryTopeEventos {

    static final Duration VENTANA_REPETIDO = Duration.ofHours(1);
    static final int POR_PUNTO_HORA = 10;
    static final int POR_PUNTO_DIA = 30;
    static final int TOTAL_DIA = 150;
    static final int MAX_CLAVES = 500;
    private static final String PREFIJO_ALERTA = "[ALERTA-";
    private static final Pattern NUMEROS = Pattern.compile("\\d+");

    private final Clock clock;
    /** Hash del texto y momento en que salió. Orden de inserción: el más viejo primero. */
    private final Map<String, Long> textos = new LinkedHashMap<>();
    /** Puntos del código vistos hoy. */
    private final Map<String, Punto> puntos = new HashMap<>();
    /** Cuenta compartida de los puntos que ya no caben en {@link #puntos}. */
    private Punto desborde = new Punto();
    private long dia = Long.MIN_VALUE;
    private int totalDelDia;

    private static final class Punto {
        private long inicioHora;
        private int enHora;
        private int enDia;

        private boolean hayCupo(long ahora) {
            if (ahora - inicioHora >= Duration.ofHours(1).toMillis()) {
                inicioHora = ahora;
                enHora = 0;
            }
            return enHora < POR_PUNTO_HORA && enDia < POR_PUNTO_DIA;
        }

        private void contar() {
            enHora++;
            enDia++;
        }
    }

    SentryTopeEventos(Clock clock) {
        this.clock = clock;
    }

    synchronized boolean permitir(SentryEvent event) {
        Message m = event.getMessage();
        String texto = textoDe(m);
        List<SentryException> excepciones = event.getExceptions() == null ? List.of() : event.getExceptions();
        if (texto == null && excepciones.isEmpty()) return true;

        long ahora = clock.millis();
        limpiar(ahora);

        String firma = firma(excepciones);
        // Sin logger ni plantilla a propósito: un log.error y un captureMessage con el mismo texto son el mismo aviso.
        String claveTexto = hash(texto + firma + excepciones.stream().map(e -> "|" + e.getValue()).toList());
        if (textos.containsKey(claveTexto)) return false;

        String plantilla = m != null && m.getMessage() != null ? m.getMessage() : String.valueOf(texto);
        // Sin números: un aviso sin plantilla que solo cambia la cantidad sigue siendo el mismo punto.
        String clavePunto = hash(event.getLogger() + "|" + NUMEROS.matcher(plantilla).replaceAll("#") + firma);
        Punto punto = puntos.get(clavePunto);
        boolean nuevo = punto == null && puntos.size() < MAX_CLAVES;
        if (nuevo) {
            punto = new Punto();
            puntos.put(clavePunto, punto);
        } else if (punto == null) {
            punto = desborde;
        }
        boolean alerta = plantilla.startsWith(PREFIJO_ALERTA);
        if (!punto.hayCupo(ahora) || (!nuevo && !alerta && totalDelDia >= TOTAL_DIA)) return false;

        punto.contar();
        recordar(claveTexto, ahora);
        if (!alerta) totalDelDia++;
        return true;
    }

    int textosRecordados() {
        return textos.size();
    }

    /** Olvida los textos vencidos y, al cambiar el día, los puntos y el total. */
    private void limpiar(long ahora) {
        long corte = ahora - VENTANA_REPETIDO.toMillis();
        for (Iterator<Long> it = textos.values().iterator(); it.hasNext(); ) {
            if (it.next() > corte) break;
            it.remove();
        }
        long hoy = Math.floorDiv(ahora, Duration.ofDays(1).toMillis());
        if (hoy == dia) return;
        dia = hoy;
        totalDelDia = 0;
        puntos.clear();
        desborde = new Punto();
    }

    private void recordar(String claveTexto, long ahora) {
        if (textos.size() >= MAX_CLAVES) {
            Iterator<String> masViejo = textos.keySet().iterator();
            masViejo.next();
            masViejo.remove();
        }
        textos.put(claveTexto, ahora);
    }

    private static String textoDe(Message m) {
        if (m == null) return null;
        return m.getFormatted() != null ? m.getFormatted() : m.getMessage();
    }

    private static String firma(List<SentryException> excepciones) {
        StringBuilder firma = new StringBuilder();
        for (SentryException e : excepciones) {
            firma.append('|').append(e.getType()).append(lugar(e));
        }
        return firma.toString();
    }

    private static String lugar(SentryException e) {
        if (e.getStacktrace() == null || e.getStacktrace().getFrames() == null || e.getStacktrace().getFrames().isEmpty()) {
            return "";
        }
        List<SentryStackFrame> frames = e.getStacktrace().getFrames();
        SentryStackFrame origen = frames.get(frames.size() - 1);
        // En errores de base el origen es el traductor de Spring: el punto nuestro más cercano los distingue.
        for (int i = frames.size() - 1; i >= 0; i--) {
            String modulo = frames.get(i).getModule();
            if (modulo != null && modulo.startsWith("com.hotclick.")) {
                return punto(origen) + punto(frames.get(i));
            }
        }
        return punto(origen);
    }

    private static String punto(SentryStackFrame frame) {
        return "@" + frame.getModule() + ":" + frame.getLineno();
    }

    private static String hash(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
