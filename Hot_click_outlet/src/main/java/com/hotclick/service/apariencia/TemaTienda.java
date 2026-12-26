package com.hotclick.service.apariencia;

import java.util.List;
import java.util.Locale;

/**
 * Lista blanca de la apariencia de la tienda pública. Es el ÚNICO lugar del backend que hay que tocar para agregar un
 * tema: sumá su id a {@link #IDS} (minúsculas, números y guiones, hasta 40 caracteres) con el mismo id que dibuja el
 * frontend. No borres un id ya publicado: los negocios que lo eligieron lo tienen guardado.
 */
public final class TemaTienda {

    public static final List<String> IDS = List.of(
        // Los 8 estilos que la tienda ya dibujaba (EstiloTienda)
        "panaderia", "cafe", "casero", "moda", "casa", "mano", "tecnologia", "natural",
        // Temas nuevos
        "clasico", "minimalista", "elegante", "nocturno", "oceano", "playa",
        "bosque", "montana", "atardecer", "tropical", "floral", "pastel",
        "vibrante", "retro", "urbano", "industrial", "infantil", "mascotas",
        "deportivo", "belleza", "gourmet", "festivo");

    public static final String MODO_POR_DEFECTO = "cubrir";
    /** Cómo se acomoda la imagen: llena el espacio, se ve entera, o se repite. */
    public static final List<String> MODOS_FONDO = List.of(MODO_POR_DEFECTO, "ajustar", "mosaico");

    static final String MSG_TEMA = "El tema de la tienda no es válido. Elegí uno de la lista o dejalo vacío.";
    static final String MSG_MODO = "La forma de mostrar el fondo no es válida. Elegí una de la lista.";

    private TemaTienda() { }

    /** Vacío → {@code null} (sin tema). Fuera de la lista → {@link IllegalArgumentException} (400). */
    public static String normalizar(String valor) {
        if (valor == null || valor.isBlank()) return null;
        return enLista(valor, IDS, MSG_TEMA);
    }

    /** Vacío → {@link #MODO_POR_DEFECTO}. Fuera de la lista → {@link IllegalArgumentException} (400). */
    public static String normalizarModo(String valor) {
        if (valor == null || valor.isBlank()) return MODO_POR_DEFECTO;
        return enLista(valor, MODOS_FONDO, MSG_MODO);
    }

    private static String enLista(String valor, List<String> permitidos, String mensaje) {
        String limpio = valor.trim().toLowerCase(Locale.ROOT);
        if (!permitidos.contains(limpio)) throw new IllegalArgumentException(mensaje);
        return limpio;
    }
}
