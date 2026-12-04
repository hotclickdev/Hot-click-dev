package com.hotclick.service.contenido;

import java.util.Locale;
import java.util.Set;

/**
 * Reglas del video subido como archivo (función pura, sin ffmpeg): formato mp4, mov o webm, hasta 60 segundos,
 * 50 MB y 1080p. Un video vertical de 1080x1920 cuenta como 1080p (lado corto ≤ 1080, lado largo ≤ 1920).
 */
public final class VideoContenidoValidador {

    public static final long MAX_BYTES = 50L * 1024 * 1024;
    public static final double MAX_SEGUNDOS = 60.0;
    public static final int MAX_LADO_CORTO = 1080;
    public static final int MAX_LADO_LARGO = 1920;
    static final Set<String> EXTENSIONES = Set.of("mp4", "mov", "webm");

    private VideoContenidoValidador() {}

    /** Extensión permitida del nombre original, en minúsculas. */
    public static String extension(String nombreOriginal) {
        String nombre = nombreOriginal == null ? "" : nombreOriginal.toLowerCase(Locale.ROOT);
        int punto = nombre.lastIndexOf('.');
        String ext = punto >= 0 ? nombre.substring(punto + 1) : "";
        if (!EXTENSIONES.contains(ext)) throw new IllegalArgumentException("El video tiene que ser MP4, MOV o WebM");
        return ext;
    }

    public static String contentType(String extension) {
        return switch (extension) {
            case "webm" -> "video/webm";
            case "mov" -> "video/quicktime";
            default -> "video/mp4";
        };
    }

    public static void validarTamano(long bytes) {
        if (bytes <= 0) throw new IllegalArgumentException("El archivo está vacío");
        if (bytes > MAX_BYTES) throw new IllegalArgumentException("El video no puede pesar más de 50 MB");
    }

    public static void validarSonda(SondaVideo sonda, String extension) {
        if (sonda == null || !sonda.tieneVideo()) throw new IllegalArgumentException("El archivo no es un video válido");
        String formato = sonda.formato() == null ? "" : sonda.formato().toLowerCase(Locale.ROOT);
        boolean coincide = "webm".equals(extension)
            ? formato.contains("webm")
            : formato.contains("mp4") || formato.contains("mov");
        if (!coincide) throw new IllegalArgumentException("El contenido del archivo no coincide con su formato");
        if (sonda.duracionSegundos() <= 0) throw new IllegalArgumentException("No se pudo leer la duración del video");
        if (sonda.duracionSegundos() > MAX_SEGUNDOS) throw new IllegalArgumentException("El video no puede durar más de 60 segundos");
        int corto = Math.min(sonda.ancho(), sonda.alto());
        int largo = Math.max(sonda.ancho(), sonda.alto());
        if (corto <= 0) throw new IllegalArgumentException("No se pudo leer la resolución del video");
        if (corto > MAX_LADO_CORTO || largo > MAX_LADO_LARGO) {
            throw new IllegalArgumentException("El video no puede superar la resolución 1080p");
        }
    }

    /** Segundos donde se sacan los 3 fotogramas: 10 %, 50 % y 90 % de la duración. */
    public static double[] momentosDeFotogramas(double duracionSegundos) {
        double fin = Math.max(0.0, duracionSegundos - 0.1);
        return new double[] {
            Math.min(duracionSegundos * 0.10, fin),
            Math.min(duracionSegundos * 0.50, fin),
            Math.min(duracionSegundos * 0.90, fin)
        };
    }
}
