package com.hotclick.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Moderación de contenido textual.
 * Rechaza texto que contenga términos explícitos o para adultos.
 * Aplica normalización (minúsculas, sin tildes, leet speak) antes de comparar
 * para detectar evasiones comunes como "p0rn0" o "s3x0".
 */
@Service
public class TextModerationService {

    private static final Logger log = LoggerFactory.getLogger(TextModerationService.class);

    public record ModerationResult(boolean safe, String reason) {}

    // -----------------------------------------------------------------------
    // Blocklist: términos inequívocamente inapropiados para un e-commerce
    // Organizados por categoría para facilitar mantenimiento.
    // -----------------------------------------------------------------------

    /** Palabras individuales (se comparan contra tokens completos). */
    private static final Set<String> BLOCKED_WORDS = Set.of(
        // -- Pornografía --
        "porno", "pornografia", "pornografico", "pornograficos",
        "porn", "pornography", "pornographic",
        "xxx",
        "hentai",
        // -- Servicios sexuales --
        "sexoservicio", "sexoservidora", "sexoservidor",
        "putero", "puticlub", "prostibulo",
        "brothel", "whorehouse",
        "escort",           // contexto de servicios sexuales
        "onlyfans",
        "strippear", "striptease",
        // -- Actos sexuales explícitos --
        "coger",            // CR: relación sexual
        "follar",
        "chingar",
        "culiar",
        "blowjob", "handjob", "rimjob",
        "cumshot", "creampie", "bukake", "bukakke",
        "gangbang",
        "orgasmo", "orgasm",
        "masturbacion", "masturbate",
        "eyaculacion", "ejaculation",
        // -- Contenido visual explícito --
        "desnudo", "desnuda",
        "nude", "naked",
        "upskirt", "voyeur",
        // -- Drogas (venta) --
        "cocaina", "cocaine",
        "heroina", "heroin",
        "metanfetamina", "methamphetamine",
        "crack",            // droga
        "fentanilo", "fentanyl",
        "lsd", "mdma", "extasis",
        // -- Términos de odio (slurs más comunes) --
        "nazi", "nazismo"
    );

    /** Frases de dos o más palabras (se buscan como trozo de texto que inicia al comienzo de una palabra). */
    private static final List<String> BLOCKED_PHRASES = List.of(
        "contenido adulto",
        "adult content",
        "material pornografico",
        "video porno",
        "foto porno",
        "venta de drogas",
        "crystal meth",
        "comprar cocaina",
        "comprar heroina",
        "comprar droga",
        "sexo explicito",
        "explicit sex",
        "servicio sexual",
        "servicios sexuales",
        "dama de compania",
        "chica de servicio",
        "strip club",
        "sex tape",
        "sex video",
        "sexo oral",
        "sexo anal"
    );

    /** Misma lista precompilada: trozo de texto que inicia al comienzo de una
     *  palabra; el final queda libre para no perder plurales. */
    private static final List<Pattern> BLOCKED_PHRASES_PATRON = BLOCKED_PHRASES.stream()
            .map(frase -> Pattern.compile("(?<![a-z0-9])" + Pattern.quote(frase)))
            .toList();

    // Patrón para extraer tokens (letras y dígitos)
    private static final Pattern TOKEN_SPLITTER = Pattern.compile("[^a-z0-9]+");

    // Signos que pueden leerse como letra o como separador
    private static final Pattern SIGNOS_AMBIGUOS = Pattern.compile("[+!|]");

    // Dos espacios, saltos de línea o guiones en medio de una frase
    private static final Pattern SEPARADORES_FRASE = Pattern.compile("[\\s-]+");

    // Colapsar caracteres repetidos 3+ veces → 2: "seeeex" → "seex", "poooorno" → "poorno"
    private static final Pattern LETRAS_REPETIDAS = Pattern.compile("(.)\\1{2,}");

    // -----------------------------------------------------------------------

    /**
     * Verifica si el texto es apropiado para publicar en la plataforma.
     * Revisa una o varias cadenas concatenadas (nombre + descripcion, etc.).
     */
    public ModerationResult moderar(String... campos) {
        for (String campo : campos) {
            if (campo == null || campo.isBlank()) continue;

            for (String norm : normalizar(campo)) {
                String plano = SEPARADORES_FRASE.matcher(norm).replaceAll(" ");
                String colapsado = LETRAS_REPETIDAS.matcher(plano).replaceAll("$1$1");

                // Revisión de frases primero (más específicas)
                for (int i = 0; i < BLOCKED_PHRASES_PATRON.size(); i++) {
                    if (BLOCKED_PHRASES_PATRON.get(i).matcher(colapsado).find()) {
                        log.info("[TextMod] Frase bloqueada detectada: '{}'", BLOCKED_PHRASES.get(i));
                        return new ModerationResult(false, "Contenido inapropiado detectado");
                    }
                }

                // Revisión token a token, antes y después de acortar letras repetidas
                for (String fuente : new String[] { plano, colapsado }) {
                    String[] tokens = TOKEN_SPLITTER.split(fuente);
                    for (int i = 0; i < tokens.length; i++) {
                        String token = tokens[i];
                        if (token.length() < 3) continue; // ignorar tokens muy cortos
                        if (BLOCKED_WORDS.contains(token) && !esTalla(tokens, i)) {
                            log.info("[TextMod] Palabra bloqueada detectada: '{}'", token);
                            return new ModerationResult(false, "Contenido inapropiado detectado");
                        }
                    }
                }
            }
        }
        return new ModerationResult(true, null);
    }

    /** «XXX-L» y «XXX Large» son tallas: no bloquear "xxx" cuando le sigue la talla.
     *  Se tolera un signo pegado leído como letra («XXX-L!», «XXX Large+»). */
    private boolean esTalla(String[] tokens, int i) {
        return tokens[i].equals("xxx") && i + 1 < tokens.length
                && (tokens[i + 1].equals("l") || tokens[i + 1].equals("large")
                    || tokens[i + 1].matches("(l|large)[it]+"));
    }

    // -----------------------------------------------------------------------

    private List<String> normalizar(String texto) {
        // 1. Minúsculas
        String s = texto.toLowerCase(Locale.ROOT);

        // 2. Eliminar tildes y diacríticos
        s = Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");

        // 3. Leet speak básico. Los signos +, ! y | se revisan en dos lecturas:
        //    como letra ("sex!" → "sexi") y como separador ("sex!" → "sex ")
        List<String> lecturas = new ArrayList<>(2);
        for (boolean comoLetra : new boolean[] { true, false }) {
            String v = s.replace("0", "o")
                 .replace("3", "e")
                 .replace("@", "a")
                 .replace("1", "i")
                 .replace("$", "s")
                 .replace("4", "a")
                 .replace("5", "s")
                 .replace("7", "t");
            if (comoLetra) {
                v = v.replace("+", "t")
                     .replace("!", "i")
                     .replace("|", "i");
            } else {
                v = SIGNOS_AMBIGUOS.matcher(v).replaceAll(" ");
            }
            lecturas.add(v);
        }
        return lecturas;
    }
}
