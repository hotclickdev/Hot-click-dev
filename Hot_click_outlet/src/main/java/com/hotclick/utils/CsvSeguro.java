package com.hotclick.utils;

import java.util.regex.Pattern;

/**
 * Celdas CSV seguras: neutraliza inyeccion de formulas (OWASP CSV injection) y entrecomilla
 * lo necesario. Misma regla que frontend/src/utils/neutralizarFormula.ts.
 */
public final class CsvSeguro {

    /** Invisibles o de control al inicio que Excel/Sheets ignoran antes de leer el primer caracter. */
    private static final String IGNORABLES =
        "[\\s\\p{Cc}\\p{Cf}\\p{Zs}\\u00A0\\u00AD\\u034F\\u115F\\u1160\\u17B4\\u17B5\\u180B-\\u180F"
        + "\\u200B-\\u200F\\u2060-\\u206F\\u3000\\u3164\\uFE00-\\uFE0F\\uFEFF\\uFFA0]*";
    /** Activadores de formula: = + - @ tab CR y sus formas de ancho completo. */
    private static final Pattern INICIO_FORMULA =
        Pattern.compile("^" + IGNORABLES + "[=+\\-@\\t\\r\\uFF1D\\uFF0B\\uFF0D\\uFF20]");
    /** Numeros y telefonos legitimos: -5, -5.5, +50688881234, +506 8888-8888. */
    private static final Pattern NUMERO_LITERAL = Pattern.compile(
        "^(?:[-+]?\\d+(?:[.,]\\d+)?|\\+\\d{1,3}(?:[ -]?\\d{2,}){1,4})$");

    private CsvSeguro() {}

    /** Indica si Excel/Sheets podria leer el texto como formula. */
    public static boolean empiezaComoFormula(String s) {
        return s != null && INICIO_FORMULA.matcher(s).find();
    }

    /** Antepone apostrofo a texto que parezca formula; no toca numeros ni telefonos. */
    public static String neutralizar(String s) {
        if (s == null) return "";
        if (!empiezaComoFormula(s) || NUMERO_LITERAL.matcher(s).matches()) return s;
        return "'" + s;
    }

    /** Celda lista para escribir: neutralizada y entrecomillada si lleva ; , " CR o LF. */
    public static String celda(Object valor) {
        if (valor == null) return "";
        String s = neutralizar(valor.toString());
        if (s.indexOf(';') >= 0 || s.indexOf(',') >= 0 || s.indexOf('"') >= 0
                || s.indexOf('\r') >= 0 || s.indexOf('\n') >= 0) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
