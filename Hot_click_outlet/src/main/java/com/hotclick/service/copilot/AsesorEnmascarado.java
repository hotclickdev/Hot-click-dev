package com.hotclick.service.copilot;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Oculta datos sensibles del texto que irá a soporte: contraseñas y claves, tarjetas, correos, teléfonos, cédulas
 * y datos de clientes escritos con etiqueta. Los patrones no tienen repeticiones anidadas (sin riesgo de ReDoS).
 * Cada parte oculta se devuelve aparte para que la vista previa la muestre tachada.
 */
public final class AsesorEnmascarado {

    public static final String OCULTO = "[dato oculto]";

    public record Parte(String texto, boolean oculto) {}

    public record Resultado(String texto, List<Parte> partes, int ocultos) {}

    /** @param grupo 0 = oculta todo lo que coincide; 1 = solo el primer grupo (el valor tras la etiqueta) */
    private record Regla(Pattern patron, int grupo, Predicate<String> valida) {}

    private static final String ETIQUETAS_SECRETO = "contrase[nñ]a|clave|password|passwd|pin|token|api[_ -]?key|secret|cvv|cvc";
    private static final String ETIQUETAS_DATO =
        "cliente|comprador|direcci[oó]n|domicilio|c[eé]dula|tel[eé]fono|celular|correo|email|tarjeta|cuenta|iban";

    private static final List<Regla> REGLAS = List.of(
        new Regla(Pattern.compile("(?iu)\\bbearer\\s+[A-Za-z0-9._~+/=-]{8,}"), 0, s -> true),
        new Regla(Pattern.compile("\\beyJ[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]*"), 0, s -> true),
        new Regla(Pattern.compile("\\bsk-[A-Za-z0-9_-]{16,}"), 0, s -> true),
        new Regla(Pattern.compile("(?iu)\\b(?:" + ETIQUETAS_SECRETO + ")\\b\\s*(?:es|:|=)\\s*\\S{1,200}"), 0, s -> true),
        new Regla(Pattern.compile("[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9.-]{1,255}\\.[A-Za-z]{2,}"), 0, s -> true),
        // Secuencias con 7+ dígitos (teléfono, cédula, tarjeta): sin tocar «ORD-2026-00123», precios con ₡ ni fechas.
        new Regla(Pattern.compile("(?<![\\dA-Za-z\\-₡¢$])\\+?\\d[\\d ().-]{5,}\\d(?![\\dA-Za-z])"), 0, AsesorEnmascarado::esNumeroSensible),
        new Regla(Pattern.compile("\\b[A-Za-z0-9_-]{32,}\\b"), 0, AsesorEnmascarado::parecePasswordLarga),
        new Regla(Pattern.compile("(?iu)\\b(?:" + ETIQUETAS_DATO + ")\\b\\s*:\\s*([^\\n,;]{1,80})"), 1,
            s -> !s.contains(OCULTO)));

    private static final Pattern FECHA = Pattern.compile("\\d{4}-\\d{1,2}-\\d{1,2}|\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}");

    private AsesorEnmascarado() {}

    private static boolean esNumeroSensible(String s) {
        if (FECHA.matcher(s.trim()).matches()) return false;
        return s.chars().filter(Character::isDigit).count() >= 7;
    }

    private static boolean parecePasswordLarga(String s) {
        return s.chars().anyMatch(Character::isDigit) && s.chars().anyMatch(Character::isLetter);
    }

    public static Resultado enmascarar(String texto) {
        List<Parte> partes = new ArrayList<>();
        if (texto == null || texto.isEmpty()) return new Resultado("", partes, 0);
        partes.add(new Parte(texto, false));
        for (Regla r : REGLAS) {
            List<Parte> nuevas = new ArrayList<>();
            for (Parte p : partes) {
                if (p.oculto()) nuevas.add(p); else partir(p.texto(), r, nuevas);
            }
            partes = nuevas;
        }
        StringBuilder sb = new StringBuilder();
        int ocultos = 0;
        for (Parte p : partes) {
            if (p.oculto()) { sb.append(OCULTO); ocultos++; } else sb.append(p.texto());
        }
        return new Resultado(sb.toString(), partes, ocultos);
    }

    private static void partir(String texto, Regla r, List<Parte> salida) {
        Matcher m = r.patron().matcher(texto);
        int cursor = 0;
        while (m.find()) {
            int ini = m.start(r.grupo());
            int fin = m.end(r.grupo());
            if (ini < 0 || !r.valida().test(m.group(r.grupo()))) continue;
            if (ini > cursor) salida.add(new Parte(texto.substring(cursor, ini), false));
            salida.add(new Parte(texto.substring(ini, fin), true));
            cursor = fin;
        }
        if (cursor < texto.length()) salida.add(new Parte(texto.substring(cursor), false));
    }
}
