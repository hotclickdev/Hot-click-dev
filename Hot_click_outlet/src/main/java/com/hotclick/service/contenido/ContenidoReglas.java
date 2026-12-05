package com.hotclick.service.contenido;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Reglas de negocio del espacio de contenido que no dependen de la base ni de servicios externos. */
public final class ContenidoReglas {

    public static final Set<String> TIPOS = Set.of("DETRAS", "CONSEJO", "USO", "HISTORIA");
    public static final int MAX_TITULO = 80;
    public static final int MAX_INTRO = 600;
    public static final int MAX_PASOS = 8;
    public static final int MAX_PASO = 140;
    public static final int MAX_IMAGENES = 5;
    public static final int MAX_PRODUCTOS = 3;

    /** Cupo de videos subidos como archivo (activos = no rechazados) por plan. */
    static final int CUPO_EMPRENDEDOR = 3;
    static final int CUPO_PYME = 15;
    static final int CUPO_PLUS = 40;

    /** Fragmentos de la categoría del negocio que lo hacen "de moda" (comparados sin tildes y en minúsculas). */
    private static final List<String> FRAGMENTOS_MODA = List.of(
        "ropa", "moda", "vestid", "calzado", "zapato", "boutique", "textil", "lenceria", "accesorio", "joyeria");

    private ContenidoReglas() {}

    /**
     * Videos de archivo activos que permite el plan: Emprendedor 3, PYME 15, Negocio Plus 40. Un plan desconocido
     * (por ejemplo el gratuito de prueba) recibe el cupo de Emprendedor.
     */
    public static int cupoVideos(String nombrePlan) {
        String plan = nombrePlan == null ? "" : nombrePlan.trim().toUpperCase(Locale.ROOT);
        return switch (plan) {
            case "PYME" -> CUPO_PYME;
            case "NEGOCIO_PLUS" -> CUPO_PLUS;
            default -> CUPO_EMPRENDEDOR;
        };
    }

    /** True si la categoría del negocio es de moda/ropa: ahí se acepta una persona modelando la prenda. */
    public static boolean esNegocioDeModa(String categoriaNegocio) {
        if (categoriaNegocio == null || categoriaNegocio.isBlank()) return false;
        String c = Normalizer.normalize(categoriaNegocio, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        return FRAGMENTOS_MODA.stream().anyMatch(c::contains);
    }

    /** Clave de un video del negocio: {@code contenido/videos/{empresaId}/{uuid}.{mp4|mov|webm}}. */
    public static boolean claveVideoValida(String clave, Long empresaId) {
        if (clave == null || empresaId == null) return false;
        return clave.matches("contenido/videos/" + empresaId + "/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(mp4|mov|webm)");
    }

    public static String prefijoVideos(Long empresaId) {
        return "contenido/videos/" + empresaId + "/";
    }
}
