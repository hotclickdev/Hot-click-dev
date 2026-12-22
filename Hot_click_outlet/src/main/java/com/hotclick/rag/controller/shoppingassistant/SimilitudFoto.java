package com.hotclick.rag.controller.shoppingassistant;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Puntaje de parecido de un resultado de la búsqueda por foto. No hay comparación imagen contra imagen, así que la
 * posición en la lista no alcanza para decir «Muy parecido»: hace falta que el nombre del producto contenga completa
 * una etiqueta detectada de dos palabras o más («Sillón verde» en «Sillón de sala verde»). Una sola palabra («Taza»)
 * describe a muchos productos distintos y no cuenta.
 */
final class SimilitudFoto {

    /** Igual o mayor a {@code SIMILITUD_ALTA} (80) del frontend: se rotula «Muy parecido». */
    static final int ALTA = 90;
    private static final int BASE = 74;
    private static final int PASO = 4;
    private static final int MINIMO = 50;
    private static final int MIN_PALABRAS = 2;
    private static final int MIN_LETRAS = 3;
    private static final Set<String> VACIAS = Set.of("con", "del", "las", "los", "para", "por", "una", "and", "for", "the", "with");

    private SimilitudFoto() {}

    static int puntaje(List<String> etiquetas, String nombreProducto, int posicion) {
        Set<String> nombre = palabras(nombreProducto);
        boolean coincide = etiquetas.stream()
            .map(SimilitudFoto::palabras)
            .anyMatch(e -> e.size() >= MIN_PALABRAS && nombre.containsAll(e));
        return coincide ? ALTA : Math.max(MINIMO, BASE - PASO * posicion);
    }

    private static Set<String> palabras(String texto) {
        if (texto == null) return Set.of();
        String plano = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        return Arrays.stream(plano.split("[^a-z0-9]+"))
            .filter(p -> p.length() >= MIN_LETRAS && !VACIAS.contains(p))
            .collect(Collectors.toSet());
    }
}
