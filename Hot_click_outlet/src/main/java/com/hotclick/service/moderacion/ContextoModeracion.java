package com.hotclick.service.moderacion;

/**
 * Para qué se mira la imagen. {@link Tipo#GENERAL} es el filtro de siempre (productos, blog, logos...) y no cambia.
 * Los otros dos aplican la política v3 del espacio de contenido de las tiendas.
 *
 * @param tipo        qué reglas aplican
 * @param negocioModa true si el negocio es de moda/ropa: solo ahí se acepta una persona modelando la prenda
 */
public record ContextoModeracion(Tipo tipo, boolean negocioModa) {

    public enum Tipo {
        /** Filtro de siempre (política v2). */
        GENERAL,
        /** Foto del espacio de contenido: sin textos encima, y solo lugar de trabajo o producto solo. */
        CONTENIDO_FOTO,
        /** Fotograma de un video subido: el texto manda a revisión, nunca rechaza (los subtítulos son comunes). */
        CONTENIDO_FOTOGRAMA
    }

    public static final ContextoModeracion GENERAL = new ContextoModeracion(Tipo.GENERAL, false);

    public static ContextoModeracion fotoContenido(boolean negocioModa) {
        return new ContextoModeracion(Tipo.CONTENIDO_FOTO, negocioModa);
    }

    public static ContextoModeracion fotogramaContenido(boolean negocioModa) {
        return new ContextoModeracion(Tipo.CONTENIDO_FOTOGRAMA, negocioModa);
    }

    public boolean esContenido() {
        return tipo != Tipo.GENERAL;
    }
}
