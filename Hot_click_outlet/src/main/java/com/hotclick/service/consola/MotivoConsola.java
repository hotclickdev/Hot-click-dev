package com.hotclick.service.consola;

/** Motivo obligatorio de los cambios que el ADMIN de plataforma hace en el equipo de un negocio. */
public final class MotivoConsola {

    public static final int MIN = 5;
    /** Deja lugar en el detalle de auditoría (500) para decir también quién y qué cambió. */
    public static final int MAX = 300;

    private MotivoConsola() {}

    public static String exigir(String motivo) {
        String limpio = motivo == null ? "" : motivo.trim();
        if (limpio.length() < MIN || limpio.length() > MAX) {
            throw new IllegalArgumentException("Escribí el motivo del cambio (entre " + MIN + " y " + MAX + " caracteres)");
        }
        return limpio;
    }
}
