package com.hotclick.service.publicchat;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracción de presupuesto máximo del mensaje del chat público.
 * Interpreta sufijos (mil/k, millón/millones) y separadores decimales/miles,
 * ignora montos que no son dinero colones y no inventa tipos de cambio.
 */
final class PublicChatBudgetExtractor {

    private PublicChatBudgetExtractor() {}

    private static final int LIMITE_INFERIOR_SIN_DIVISA = 500;
    /** Desde este monto, «$» se lee como colones (así se escribe a menudo en Costa Rica). */
    private static final long MINIMO_SIGNO_COMO_COLONES = 5_000L;
    private static final long MIL = 1_000L;
    private static final long MILLON = 1_000_000L;

    private static final Pattern P_FRASE = Pattern.compile(
        "(?:menos de|hasta|máximo|maximo|presupuesto de|no más de|no mas de|no pase de|bajo de)\\s*([₡$])?\\s*([\\d][\\d.,]*)\\s*(millones|millon|mil|k)?\\b",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern P_COLONES = Pattern.compile(
        "([₡$])?\\s*([\\d][\\d.,]*)\\s*(mil)?\\b\\s*colones?\\b",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern P_SUFAJO = Pattern.compile(
        "([₡$])?\\s*([\\d][\\d.,]*)\\s*(millones|millon|mil|k)\\b",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    /** Dólares sin duda: la palabra o «US$». */
    private static final Pattern P_DOLARES = Pattern.compile(
        "\\bd[oó]lares?\\b|\\busd\\b|us\\$",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    /** «$» con centavos (sin «mil»/«k» después): también dólares. */
    private static final Pattern P_SIGNO_CON_CENTAVOS = Pattern.compile(
        "\\$\\s*\\d[\\d.,]*[.,]\\d{2}(?!\\d|[.,]\\d|\\s*(?:mil|k\\b))",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern P_PALABRA_COLONES = Pattern.compile(
        "\\bcolones?\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );
    private static final Pattern P_SEPARADOR = Pattern.compile("[.,]");

    static Long extractMaxBudget(String msg) {
        String lower = msg.toLowerCase(Locale.ROOT);
        if (P_DOLARES.matcher(lower).find() || P_SIGNO_CON_CENTAVOS.matcher(lower).find()) return null;
        Long monto = buscarMonto(lower);
        if (monto != null && signoAmbiguo(lower) && monto < MINIMO_SIGNO_COMO_COLONES) return null;
        return monto;
    }

    /** «$» sin «colones» ni «₡»: un monto chico puede ser en dólares. */
    private static boolean signoAmbiguo(String lower) {
        return lower.indexOf('$') >= 0 && lower.indexOf('₡') < 0 && !P_PALABRA_COLONES.matcher(lower).find();
    }

    private static Long buscarMonto(String lower) {
        Matcher m = P_FRASE.matcher(lower);
        while (m.find()) {
            Long v = calcular(m.group(2), m.group(3));
            if (v == null) return null;
            if (m.group(3) == null && !"₡".equals(m.group(1))
                    && !P_PALABRA_COLONES.matcher(lower).find()
                    && v <= LIMITE_INFERIOR_SIN_DIVISA) {
                continue;
            }
            return v;
        }
        Matcher m2 = P_COLONES.matcher(lower);
        if (m2.find()) {
            Long v = calcular(m2.group(2), m2.group(3));
            if (v == null) return null;
            if (v > LIMITE_INFERIOR_SIN_DIVISA && v < 5_000_000L) return v;
        }
        Matcher m3 = P_SUFAJO.matcher(lower);
        if (m3.find()) {
            Long v = calcular(m3.group(2), m3.group(3));
            if (v == null) return null;
            if (v > LIMITE_INFERIOR_SIN_DIVISA && v < 5_000_000L) return v;
        }
        return null;
    }

    private static Long calcular(String numStr, String suffix) {
        long mult;
        if (suffix == null) {
            mult = 1L;
        } else {
            String s = suffix.toLowerCase(Locale.ROOT);
            if (s.equals("mil") || s.equals("k")) mult = MIL;
            else mult = MILLON;
        }
        if (mult == 1L) {
            return parseLongSeguro(numStr.replaceAll("[.,]", ""));
        }
        Matcher sm = P_SEPARADOR.matcher(numStr);
        if (sm.find()) {
            int idx = sm.start();
            String despues = numStr.substring(idx + 1);
            if (!P_SEPARADOR.matcher(despues).find() && (despues.length() == 1 || despues.length() == 2)) {
                return conDecimal(numStr.substring(0, idx), despues, mult);
            }
        }
        return multiplicar(parseLongSeguro(numStr.replaceAll("[.,]", "")), mult);
    }

    private static Long conDecimal(String parteEntera, String decimales, long mult) {
        Long base = parseLongSeguro(parteEntera.replaceAll("[.,]", ""));
        if (base == null) return null;
        long frac = Long.parseLong(decimales);
        long den = decimales.length() == 1 ? 10L : 100L;
        Long ent = multiplicar(base, mult);
        if (ent == null) return null;
        Long fr = multiplicar(frac, mult / den);
        if (fr == null) return null;
        if (ent > Long.MAX_VALUE - fr) return null;
        return ent + fr;
    }

    private static Long multiplicar(Long a, long b) {
        if (a == null || a == 0L) return a;
        if (b > Long.MAX_VALUE / a || b < Long.MIN_VALUE / a) return null;
        return a * b;
    }

    private static Long parseLongSeguro(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
