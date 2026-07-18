package com.hotclick.utils;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * Formato canónico de montos en colones costarricenses.
 * Regla del proyecto: montos enteros, locale es-CR (agrupa miles con espacio fino).
 */
public final class Colones {

    private static final Locale ES_CR = Locale.forLanguageTag("es-CR");

    private Colones() {}

    /** "₡1 234 567" — con símbolo. */
    public static String format(Number monto) {
        return "₡" + numero(monto);
    }

    /** "1 234 567" — sin símbolo, para plantillas que ya concatenan ₡. */
    public static String numero(Number monto) {
        long v = monto == null ? 0L : monto.longValue();
        // instancia por llamada: NumberFormat no es thread-safe
        return NumberFormat.getInstance(ES_CR).format(v);
    }
}
