package com.hotclick.utils;

import java.util.regex.Pattern;

/**
 * Color de marca de un negocio: hexadecimal #RRGGBB (mayúsculas o minúsculas).
 * Vacío o null = sin color (se conserva el comportamiento anterior); cualquier otro texto se rechaza con 400.
 */
public final class ColorMarca {

    public static final String MENSAJE = "El color debe tener el formato #RRGGBB, por ejemplo #1747A8";

    private static final Pattern HEX = Pattern.compile("^#[0-9A-Fa-f]{6}$");

    public static final String PRIMARIO = "colorPrimario";
    public static final String SECUNDARIO = "colorSecundario";
    public static final String ACENTO = "colorAcento";
    public static final String[] CLAVES = {PRIMARIO, SECUNDARIO, ACENTO};

    private ColorMarca() {}

    /** Acepta vacío/null o #RRGGBB; si no, lanza IllegalArgumentException sin repetir el valor. */
    public static void verificar(String valor) {
        if (valor == null || valor.isEmpty()) return;
        if (!HEX.matcher(valor).matches()) throw new IllegalArgumentException(MENSAJE);
    }
}
