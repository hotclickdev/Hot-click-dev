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
    /** Códecs de video aceptados (ffmpeg también corre con una lista blanca de códecs). */
    public static final Set<String> CODECS_VIDEO = Set.of("h264", "hevc", "vp8", "vp9", "av1");
    /** Fotogramas regulares: uno cada 4 s, hasta 15; más 2 en momentos al azar. */
    public static final double INTERVALO_FOTOGRAMA = 4.0;
    public static final int MAX_FOTOGRAMAS_REGULARES = 15;
    public static final int FOTOGRAMAS_AL_AZAR = 2;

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
        if (sonda.pistasVideo() > 1) throw new IllegalArgumentException("El video tiene que tener una sola pista de video");
        if (sonda.pistasNoPermitidas() > 0) {
            throw new IllegalArgumentException("El video no puede traer pistas de datos, subtítulos o adjuntos");
        }
        String codec = sonda.codec() == null ? "" : sonda.codec().toLowerCase(Locale.ROOT);
        if (!CODECS_VIDEO.contains(codec)) {
            throw new IllegalArgumentException("El video tiene que estar codificado en H.264, H.265, VP8, VP9 o AV1");
        }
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

    /**
     * Segundos donde se sacan los fotogramas: uno cada 4 s desde el inicio (hasta 15) más 2 en momentos al azar
     * (no predecibles), para que no se pueda esconder algo entre dos muestras fijas. Los regulares van primero.
     */
    public static double[] momentosDeFotogramas(double duracionSegundos, java.util.random.RandomGenerator azar) {
        double fin = Math.max(0.0, duracionSegundos - 0.1);
        int regulares = Math.clamp((long) Math.ceil(duracionSegundos / INTERVALO_FOTOGRAMA), 1, MAX_FOTOGRAMAS_REGULARES);
        double[] momentos = new double[regulares + FOTOGRAMAS_AL_AZAR];
        for (int i = 0; i < regulares; i++) momentos[i] = Math.min(i * INTERVALO_FOTOGRAMA, fin);
        for (int i = 0; i < FOTOGRAMAS_AL_AZAR; i++) momentos[regulares + i] = azar.nextDouble() * fin;
        return momentos;
    }

    /** Posición (entre los fotogramas regulares) del que sirve de póster: el del medio. */
    public static int indicePoster(int totalFotogramas) {
        return Math.max(0, (totalFotogramas - FOTOGRAMAS_AL_AZAR) / 2);
    }
}
