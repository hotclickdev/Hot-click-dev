package com.hotclick.service;

import java.util.List;
import java.util.Locale;

/**
 * Estilos visuales que un negocio puede elegir para su tienda pública. Lista cerrada: el frontend
 * ({@code tiendaTheme.ts}) dibuja exactamente estos 8; el vacío significa «se deduce de la categoría».
 */
public final class EstiloTienda {

    public static final List<String> VALORES = List.of(
        "panaderia", "cafe", "casero", "moda", "casa", "mano", "tecnologia", "natural");

    static final String MSG_INVALIDO = "El estilo de la tienda no es válido. Elegí uno de la lista o dejalo vacío.";

    private EstiloTienda() { }

    /** Vacío o en blanco → {@code null} (sin estilo propio). Un valor fuera de la lista lanza {@link IllegalArgumentException} (400). */
    public static String normalizar(String valor) {
        if (valor == null || valor.isBlank()) return null;
        String limpio = valor.trim().toLowerCase(Locale.ROOT);
        if (!VALORES.contains(limpio)) throw new IllegalArgumentException(MSG_INVALIDO);
        return limpio;
    }
}
