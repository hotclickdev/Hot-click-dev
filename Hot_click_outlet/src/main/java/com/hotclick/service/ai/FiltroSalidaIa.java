package com.hotclick.service.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Filtro determinista de la respuesta de un modelo antes de mostrarla o enviarla.
 *
 * <p>Quita teléfonos, números SINPE, cuentas e IBAN, correos y enlaces fuera de la lista
 * permitida (por defecto solo {@code hotclick.lat} y sus subdominios). No depende del modelo:
 * aunque una descripción de producto logre inyectar instrucciones, el dato de pago o contacto
 * no llega al cliente.
 *
 * <p>Evita falsos positivos comunes: precios en colones con separador de miles, rangos de
 * precio, fechas, rangos de años, horas (usan {@code :}), cantidades cortas y códigos/SKU
 * pegados a letras o precedidos de "SKU", "pedido", "guía", etc.
 */
@Component
public class FiltroSalidaIa {

    public static final String DATO_OMITIDO = "[dato omitido]";
    public static final String ENLACE_OMITIDO = "[enlace omitido]";

    public static final String NOTA_PAGO =
        "Pagá solo desde el checkout de HotClick; nunca por SINPE, transferencia ni depósito directo a una persona.";
    public static final String NOTA_PAGO_EN =
        "Pay only through HotClick checkout; never by SINPE, transfer or deposit straight to a person.";

    private static final String TLDS = "com|net|org|info|biz|io|co|me|ly|cr|lat|app|xyz|site|online|shop|store"
        + "|link|click|top|gg|to|tk|ml|ga|cf|gq|ru|cn|us|es|mx|ai|dev|page|live|tv|cc|ws|pw|su|lol|icu|vip"
        + "|win|bid|loan|work|fun|space|website|tech|digital|email|life|world|zip|mov|sh|gl|gd|is|im|in"
        + "|uk|de|fr|br|ar|cl|pe|ve|ni|pa|gt|hn|sv|bo|ec|py|uy|do|pr|cu|eu|ca|au|jp|kr|tw|hk|sg|ph|vn|id|ng";

    private static final Pattern CORREO = Pattern.compile(
        "[\\p{L}\\p{N}._%+-]++@((?:[\\p{L}\\p{N}-]++\\.)+\\p{L}{2,})");

    private static final Pattern URL_ESQUEMA = Pattern.compile(
        "(?i)\\b(?:https?|ftp)://[^\\s<>\"'`)\\]]+");

    private static final Pattern URL_WWW = Pattern.compile(
        "(?i)(?<![\\p{L}\\p{N}@./-])www\\.[^\\s<>\"'`)\\]]+");

    private static final Pattern DOMINIO_SUELTO = Pattern.compile(
        "(?i)(?<![\\p{L}\\p{N}@./-])((?:[\\p{L}\\p{N}][\\p{L}\\p{N}-]*+\\.)+(?:" + TLDS + "))"
            + "(?![\\p{L}\\p{N}-])(?:[/?#][^\\s<>\"'`)\\]]*)?");

    /** IBAN genérico; se confirma con el dígito de control (mod 97) para no tocar SKUs. */
    private static final Pattern IBAN = Pattern.compile(
        "(?<![\\p{L}\\p{N}])[A-Z]{2}\\d{2}(?:[ -]?[A-Z0-9]){11,30}(?![\\p{L}\\p{N}])");

    /** 8 o más dígitos con separadores cortos (espacio, punto, guion, paréntesis). */
    private static final Pattern DIGITOS = Pattern.compile(
        "(?U)(?<!\\d)(?:\\+[ \\u00A0]?)?\\d(?:[ \\u00A0]?[.\\-()]?[ \\u00A0]?\\d){7,}(?!\\d)");

    private static final Pattern MILES = Pattern.compile("(?U)\\d{1,3}(?:[.,\\u00A0 ]\\d{3})+(?:,\\d{1,2})?");
    private static final Pattern FECHA = Pattern.compile(
        "(?U)\\d{4}-\\d{1,2}-\\d{1,2}|\\d{1,2}[-.]\\d{1,2}[-.]\\d{4}");
    private static final Pattern RANGO_ANIOS = Pattern.compile("(?U)((?:19|20)\\d{2}) ?- ?((?:19|20)\\d{2})");
    private static final Pattern MONEDA_ANTES = Pattern.compile("(?i)(?:₡|¢|\\$|crc|usd)\\s?$");
    private static final Pattern MONEDA_DESPUES = Pattern.compile("(?i)^\\s?(?:colones|crc|usd|d[oó]lares|i\\.?v\\.?i)");
    private static final Pattern CONTEXTO_CONTACTO = Pattern.compile(
        "(?i)(sinpe|whats|wsp|\\bwa\\b|tel|cel|m[oó]vil|n[uú]mero|phone|llam|escrib|cuenta|iban|transf|dep[oó]sit|contact)");
    private static final Pattern CONTEXTO_CODIGO = Pattern.compile(
        "(?i)(sku|c[oó]d(?:igo)?|ref(?:erencia)?|modelo|gu[ií]a|tracking|pedido|orden|factura|serie|#|n[º°o]\\.?)\\s*[:#]?\\s*$");

    private static final Pattern MENCION_PAGO = Pattern.compile(
        "(?i)(sinpe|transferencia|dep[oó]sito|iban|cuenta (?:bancaria|iban|cliente)|bank transfer|wire transfer|deposit)");

    private final List<String> dominiosPermitidos;

    public FiltroSalidaIa(@Value("${hotclick.ia.salida.dominios-permitidos:hotclick.lat}") String dominios) {
        this.dominiosPermitidos = Arrays.stream(dominios == null ? new String[0] : dominios.split(","))
            .map(d -> d.trim().toLowerCase(Locale.ROOT))
            .filter(d -> !d.isEmpty())
            .toList();
    }

    /** Solo hotclick.lat. Para tests y usos sin Spring. */
    public static FiltroSalidaIa porDefecto() {
        return new FiltroSalidaIa("hotclick.lat");
    }

    /** Filtra sin nota de pago (copilot del vendedor). */
    public String filtrar(String texto) {
        return filtrarSinNota(texto);
    }

    /**
     * Filtra y, si la respuesta menciona un medio de pago, agrega la nota que remite al checkout.
     * Para respuestas que lee un comprador.
     */
    public String filtrarParaComprador(String texto, boolean ingles) {
        String filtrado = filtrarSinNota(texto);
        if (filtrado == null || !requiereNotaPago(texto)) return filtrado;
        return filtrado.stripTrailing() + "\n\n" + (ingles ? NOTA_PAGO_EN : NOTA_PAGO);
    }

    /** true si el texto menciona un medio de pago y no remite ya al checkout. */
    public static boolean requiereNotaPago(String texto) {
        if (texto == null || texto.isBlank()) return false;
        return MENCION_PAGO.matcher(texto).find() && !texto.toLowerCase(Locale.ROOT).contains("checkout");
    }

    String filtrarSinNota(String texto) {
        if (texto == null || texto.isEmpty()) return texto;
        // Sin caracteres invisibles (U+200B, U+2060…) que partan un número o un dominio.
        String t = reemplazarCorreos(texto.replaceAll("\\p{Cf}", ""));
        t = reemplazarUrls(t, URL_ESQUEMA);
        t = reemplazarUrls(t, URL_WWW);
        t = reemplazarUrls(t, DOMINIO_SUELTO);
        t = reemplazarIban(t);
        return reemplazarDigitos(t);
    }

    private String reemplazarCorreos(String t) {
        Matcher m = CORREO.matcher(t);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String reemplazo = hostPermitido(m.group(1)) ? m.group() : DATO_OMITIDO;
            m.appendReplacement(sb, Matcher.quoteReplacement(reemplazo));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private String reemplazarUrls(String t, Pattern patron) {
        Matcher m = patron.matcher(t);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String reemplazo = hostPermitido(host(m.group())) ? m.group() : ENLACE_OMITIDO;
            m.appendReplacement(sb, Matcher.quoteReplacement(reemplazo));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** Host real de una URL: sin esquema, usuario, puerto ni ruta. "\" corta como en los navegadores. */
    static String host(String url) {
        String s = url.replaceFirst("(?i)^[a-z][a-z0-9+.-]*://", "");
        int corte = indiceCorte(s);
        String autoridad = corte >= 0 ? s.substring(0, corte) : s;
        int arroba = autoridad.lastIndexOf('@');
        if (arroba >= 0) autoridad = autoridad.substring(arroba + 1);
        int puerto = autoridad.indexOf(':');
        if (puerto >= 0) autoridad = autoridad.substring(0, puerto);
        return autoridad.toLowerCase(Locale.ROOT).replaceAll("\\.+$", "");
    }

    private static int indiceCorte(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '/' || c == '\\' || c == '?' || c == '#') return i;
        }
        return -1;
    }

    boolean hostPermitido(String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase(Locale.ROOT);
        for (String d : dominiosPermitidos) {
            if (h.equals(d) || h.endsWith("." + d)) return true;
        }
        return false;
    }

    private static String reemplazarIban(String t) {
        Matcher m = IBAN.matcher(t);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String reemplazo = ibanValido(m.group()) ? DATO_OMITIDO : m.group();
            m.appendReplacement(sb, Matcher.quoteReplacement(reemplazo));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    static boolean ibanValido(String candidato) {
        String s = candidato.replaceAll("[ -]", "");
        if (s.length() < 15 || s.length() > 34) return false;
        String reordenado = s.substring(4) + s.substring(0, 4);
        StringBuilder num = new StringBuilder();
        for (char c : reordenado.toCharArray()) {
            if (Character.isDigit(c)) num.append(c);
            else num.append(c - 'A' + 10);
        }
        return new BigInteger(num.toString()).mod(BigInteger.valueOf(97)).intValue() == 1;
    }

    private static String reemplazarDigitos(String t) {
        Matcher m = DIGITOS.matcher(t);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String reemplazo = esDatoSensible(t, m.start(), m.end()) ? DATO_OMITIDO : m.group();
            m.appendReplacement(sb, Matcher.quoteReplacement(reemplazo));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    static boolean esDatoSensible(String t, int inicio, int fin) {
        String num = t.substring(inicio, fin);
        String antes = t.substring(Math.max(0, inicio - 24), inicio);
        String despues = t.substring(fin, Math.min(t.length(), fin + 12));
        if (esMonto(num, antes, despues)) return false;
        if (FECHA.matcher(num).matches() || esRangoAnios(num)) return false;
        return !esCodigo(t, inicio, num, antes);
    }

    private static boolean esMonto(String num, String antes, String despues) {
        String[] partes = num.split("\\s?[-–]\\s?");
        for (String p : partes) {
            if (!MILES.matcher(p.trim()).matches()) return false;
        }
        boolean moneda = MONEDA_ANTES.matcher(antes).find() || MONEDA_DESPUES.matcher(despues).find();
        return moneda || partes.length >= 2;
    }

    private static boolean esRangoAnios(String num) {
        Matcher m = RANGO_ANIOS.matcher(num);
        if (!m.matches()) return false;
        int a = Integer.parseInt(m.group(1));
        int b = Integer.parseInt(m.group(2));
        return b >= a && b - a <= 10;
    }

    /** Código o SKU: dígitos corridos (sin separadores) pegados a letras o tras "SKU", "pedido", etc. */
    private static boolean esCodigo(String t, int inicio, String num, String antes) {
        if (!num.chars().allMatch(Character::isDigit)) return false;
        if (CONTEXTO_CONTACTO.matcher(antes).find()) return false;
        boolean pegadoALetra = inicio > 0 && (Character.isLetter(t.charAt(inicio - 1))
            || (inicio > 1 && "-_".indexOf(t.charAt(inicio - 1)) >= 0 && Character.isLetter(t.charAt(inicio - 2))));
        return pegadoALetra || CONTEXTO_CODIGO.matcher(antes).find();
    }
}
