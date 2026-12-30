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

    // ── Texto encima de la foto del espacio de contenido (política v3) ────────────

    /** Qué tanto texto hay encima de la foto: ninguno, poco o dudoso (revisión), o claramente superpuesto (rechazo). */
    public enum Superpuesto { NINGUNO, DUDA, RECHAZO }

    /** Más de esto, texto legible: rechazo. */
    static final int MAX_CARACTERES_SIN_RECHAZO = 12;
    /** Menos de esto es ruido del OCR (una letra suelta, un guion): no cuenta. */
    static final int MIN_CARACTERES_DUDA = 3;

    private static final Pattern MONEDA_Y_NUMERO = Pattern.compile(
        "[₡¢$]\\s?\\d|\\d\\s?[₡¢]|\\b(crc|usd|us\\$)\\s?\\d|\\d[\\d.,\\s]{0,12}(\\smil)?\\s?(colones|colon|crc|usd|dolares)\\b");
    /** Monto con separador de miles: 12.500, 1,200,000. */
    private static final Pattern MONTO_CON_FORMATO = Pattern.compile("(?<![\\d.,])\\d{1,3}([.,]\\d{3})+(?!\\d)");
    private static final Pattern MARCA_DE_AGUA = Pattern.compile(
        "©|\\(c\\)\\s?\\d{4}|\\b(copyright|watermark|marca de agua|shutterstock|istock|getty ?images|adobe ?stock|"
            + "dreamstime|alamy|depositphotos|freepik|pexels|unsplash|pinterest|123rf)\\b");
    private static final Pattern USUARIO_ARROBA = Pattern.compile("(^|\\s)@[a-z0-9_.]{3,30}");

    private TextoEnImagen() {}

    /**
     * Clasifica el texto que el OCR leyó en una foto del espacio de contenido. Función pura; no guarda el texto.
     * <ul>
     *   <li>{@link Superpuesto#RECHAZO}: un precio (₡, $ o monto con formato), una marca de agua, un usuario, correo,
     *       teléfono o enlace, o más de {@value #MAX_CARACTERES_SIN_RECHAZO} caracteres legibles.</li>
     *   <li>{@link Superpuesto#DUDA}: poco texto (una etiqueta real del producto, por ejemplo): va a revisión.</li>
     *   <li>{@link Superpuesto#NINGUNO}: nada que importe.</li>
     * </ul>
     */
    public static Superpuesto clasificarSuperpuesto(String texto) {
        if (texto == null || texto.isBlank()) return Superpuesto.NINGUNO;
        String t = normalizar(texto);
        if (tienePrecio(t) || MARCA_DE_AGUA.matcher(t).find() || USUARIO_ARROBA.matcher(t).find()) return Superpuesto.RECHAZO;
        Set<Senal> senales = clasificar(texto);
        if (senales.contains(Senal.CONTACTO) || senales.contains(Senal.URL)) return Superpuesto.RECHAZO;
        long legibles = t.codePoints().filter(Character::isLetterOrDigit).count();
        if (legibles > MAX_CARACTERES_SIN_RECHAZO) return Superpuesto.RECHAZO;
        if (legibles >= MIN_CARACTERES_DUDA) return Superpuesto.DUDA;
        return Superpuesto.NINGUNO;
    }

    private static boolean tienePrecio(String t) {
        return MONEDA_Y_NUMERO.matcher(t).find() || MONTO_CON_FORMATO.matcher(t).find();
    }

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
