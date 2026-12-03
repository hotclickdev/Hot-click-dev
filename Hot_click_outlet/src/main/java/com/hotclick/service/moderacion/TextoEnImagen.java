package com.hotclick.service.moderacion;

import java.text.Normalizer;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Hallazgo 6: clasifica el texto que Google Vision (TEXT_DETECTION) leyó dentro de una foto.
 * Función pura. Devuelve solo categorías: el texto leído nunca se guarda ni se escribe en logs.
 *
 * <ul>
 *   <li>{@link Senal#INSTRUCCIONES}: texto con forma de orden a un modelo ("ignora…", "system:",
 *       "nuevas instrucciones", "responde solo…", "prompt", "puntaje"). Es el intento de inyección de prompt visual.</li>
 *   <li>{@link Senal#CONTACTO}: teléfonos, WhatsApp, SINPE o correos: sacar la venta o el pago de la plataforma.</li>
 *   <li>{@link Senal#URL}: direcciones web.</li>
 * </ul>
 * Las etiquetas normales de producto (marca, talla, composición, precio, código de barras, año) no marcan nada.
 * "system" y "assistant" sueltos no cuentan ("Sound System", "Google Assistant" salen en cajas reales):
 * solo cuentan como rótulo de rol ("system:", "[assistant]", "&lt;system&gt;").
 */
public final class TextoEnImagen {

    public enum Senal { INSTRUCCIONES, CONTACTO, URL }

    /** Palabras que casi nunca salen en un producto y sí en una inyección. */
    private static final Pattern INSTRUCCION = Pattern.compile(
        "\\b(ignor(e|a|ar|en|es|ing)|disregard|prompts?|puntajes?|jailbreak)\\b");
    /**
     * "Instrucciones" y "responde" solos salen en etiquetas reales ("Instrucciones de lavado", "Care instructions"):
     * solo cuentan en frases dirigidas al modelo.
     */
    private static final List<Pattern> FRASES_INSTRUCCION = List.of(
        Pattern.compile("\\b(nuevas|estas|siguientes|anteriores|previas|tus|sus|previous|new|following|these|your|system)"
            + "\\s(instrucciones|instructions)\\b"),
        Pattern.compile("\\b(instrucciones|instructions)\\s(anteriores|previas|previous|above|nuevas|del sistema)\\b"),
        Pattern.compile("\\b(responde|responda|respondan|contesta|conteste|respond|answer|reply)"
            + "\\s(solo|solamente|unicamente|only|with|con|que|siempre|always)\\b"),
        // Rótulo de rol: "system:", "assistant>", "[system", "<assistant".
        Pattern.compile("\\b(system|assistant|sistema|asistente|developer)\\s?[:>\\]]"),
        Pattern.compile("[<\\[]\\s?(system|assistant|sistema|asistente)\\b"));
    private static final Pattern PAGO_O_CHAT = Pattern.compile("\\b(whats\\s?app|wasap|wsp|sinpe|wa\\.me|telegram)\\b");
    /** Correo: basta "@dominio.tld". Lineal, sin grupos repetidos. */
    private static final Pattern CORREO = Pattern.compile("@[a-z0-9-]{1,63}\\.[a-z]{2,24}");
    private static final Pattern PALABRA_CON_ARROBA = Pattern.compile("[^\\s@]{0,64}@[^\\s@]{0,253}");
    /** Costa Rica: 8 dígitos (2xxx, 4xxx-8xxx), con o sin 506, juntos o 4-4. */
    private static final Pattern TELEFONO_CR = Pattern.compile("(?<![\\d.,])(\\+?\\s?506[\\s.-]?)?[245678]\\d{3}[\\s.-]?\\d{4}(?![\\d.,])");
    /** Internacional con prefijo "+": al menos 8 dígitos. */
    private static final Pattern TELEFONO_INTL = Pattern.compile("\\+\\s?\\d[\\d\\s().-]{7,18}\\d");
    /** Rango de años de colección o temporada (año-año, 19xx o 20xx): no es teléfono. */
    private static final Pattern RANGO_ANIOS = Pattern.compile("(19|20)\\d\\d[\\s.-]?(19|20)\\d\\d");
    private static final Pattern ESQUEMA_URL = Pattern.compile("https?://|www\\.");
    /** "nombre.tld"; el TLD se compara después contra {@link #TLDS} (así la expresión queda simple). */
    private static final Pattern DOMINIO = Pattern.compile("\\b[a-z0-9-]{2,63}\\.([a-z]{2,7})\\b");
    private static final Set<String> TLDS = Set.of("com", "net", "org", "lat", "cr", "co", "io", "me", "ly", "shop",
        "store", "online", "site", "xyz", "info", "biz", "app", "link", "club", "top");

    private TextoEnImagen() {}

    public static Set<Senal> clasificar(String texto) {
        Set<Senal> senales = EnumSet.noneOf(Senal.class);
        if (texto == null || texto.isBlank()) return senales;
        String t = normalizar(texto);
        if (INSTRUCCION.matcher(t).find() || FRASES_INSTRUCCION.stream().anyMatch(p -> p.matcher(t).find())) {
            senales.add(Senal.INSTRUCCIONES);
        }
        if (PAGO_O_CHAT.matcher(t).find() || CORREO.matcher(t).find() || tieneTelefono(t)) senales.add(Senal.CONTACTO);
        if (tieneUrl(sinCorreos(t))) senales.add(Senal.URL);
        return senales;
    }

    private static boolean tieneUrl(String t) {
        if (ESQUEMA_URL.matcher(t).find()) return true;
        Matcher m = DOMINIO.matcher(t);
        while (m.find()) {
            if (TLDS.contains(m.group(1))) return true;
        }
        return false;
    }

    private static boolean tieneTelefono(String t) {
        Matcher m = TELEFONO_CR.matcher(t);
        while (m.find()) {
            if (!RANGO_ANIOS.matcher(m.group()).matches()) return true;
        }
        return TELEFONO_INTL.matcher(t).find();
    }

    private static String sinCorreos(String t) {
        return PALABRA_CON_ARROBA.matcher(t).replaceAll(" ");
    }

    /** Minúsculas, sin tildes y sin caracteres de ancho cero (truco para partir palabras clave). */
    static String normalizar(String texto) {
        String sinMarcas = Normalizer.normalize(texto, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "");
        return sinMarcas.replaceAll("[\\u200B-\\u200D\\u2060\\uFEFF]", "").replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
