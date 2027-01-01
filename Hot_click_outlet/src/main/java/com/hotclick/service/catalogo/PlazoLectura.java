package com.hotclick.service.catalogo;

import java.util.concurrent.TimeUnit;

/**
 * Plazo total de una petición de importación, repartido entre sus llamadas a la IA.
 * Queda por debajo de los 120 s del proxy documentado, para que la app alcance a responder su propio aviso.
 * Vive en el hilo de la petición; se abre con try-with-resources.
 */
final class PlazoLectura implements AutoCloseable {

    static final int TOTAL_MS = 100_000;
    /** Con menos que esto no se empieza otra llamada: no alcanzaría y gastaría una consulta. */
    static final int MINIMO_LLAMADA_MS = 10_000;

    private static final ThreadLocal<Long> FIN_NANOS = new ThreadLocal<>();

    private PlazoLectura() {}

    static PlazoLectura iniciar() {
        return iniciar(TOTAL_MS);
    }

    static PlazoLectura iniciar(int totalMs) {
        FIN_NANOS.set(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(totalMs));
        return new PlazoLectura();
    }

    /** Lo que queda del plazo; sin uno abierto, el total (una sola llamada). */
    static int restanteMs() {
        Long fin = FIN_NANOS.get();
        if (fin == null) return TOTAL_MS;
        return (int) Math.max(0, TimeUnit.NANOSECONDS.toMillis(fin - System.nanoTime()));
    }

    @Override
    public void close() {
        FIN_NANOS.remove();
    }
}
