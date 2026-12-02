package com.hotclick.service.ai;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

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
 *
 * <p>Los recorridos de números, IBAN y enlaces son lineales y sin expresiones regulares
 * con repeticiones anidadas (sin riesgo de ReDoS ni de desbordar la pila).
 */
@Component
public class FiltroSalidaIa {

    public static final String DATO_OMITIDO = "[dato omitido]";
    public static final String ENLACE_OMITIDO = "[enlace omitido]";

    public static final String NOTA_PAGO =
        "Pagá solo desde el checkout de HotClick: ahí te aparecen los datos de pago, también los de SINPE. Nunca le pagués directo a una persona.";
    public static final String NOTA_PAGO_EN =
        "Pay only through HotClick checkout: it shows you the payment details, SINPE included. Never pay a person directly.";

    /** Dominios de primer nivel que se tratan como enlace aunque no lleven http:// ni www. */
    private static final Set<String> TLDS = Arrays.stream((
        "com net org info biz io co me ly cr lat app xyz site online shop store link click top gg to tk ml ga"
            + " cf gq ru cn us es mx ai dev page live tv cc ws pw su lol icu vip win bid loan work fun space"
            + " website tech digital email life world zip mov sh gl gd is im in uk de fr br ar cl pe ve ni pa"
            + " gt hn sv bo ec py uy do pr cu eu ca au jp kr tw hk sg ph vn id ng").split(" "))
        .collect(Collectors.toUnmodifiableSet());

    /** Palabras que, justo antes de un número corrido, indican un código y no un teléfono. */
    private static final Set<String> PALABRAS_CODIGO = Set.of("sku", "cod", "codigo", "código", "ref",
        "referencia", "modelo", "guia", "guía", "tracking", "pedido", "orden", "factura", "serie", "n", "nº", "no");

    /** Puntuación que puede rodear un enlace sin ser parte de él. */
    private static final String PUNTUACION_BORDE = ".,;:!?¿¡*_~";

    private static final Pattern TOKEN = Pattern.compile("[^\\s<>\"'`()\\[\\]]+");
    private static final Pattern INICIO_IBAN = Pattern.compile("(?<![\\p{L}\\p{N}])[A-Z]{2}\\d{2}");

    private static final Pattern MILES = Pattern.compile("(?U)\\d{1,3}(?:[.,\\u00A0 ]\\d{3})+(?:,\\d{1,2})?");
    private static final Pattern FECHA = Pattern.compile(
        "(?U)\\d{4}-\\d{1,2}-\\d{1,2}|\\d{1,2}[-.]\\d{1,2}[-.]\\d{4}");
    private static final Pattern RANGO_ANIOS = Pattern.compile("(?U)((?:19|20)\\d{2}) ?- ?((?:19|20)\\d{2})");
    private static final Pattern MONEDA_ANTES = Pattern.compile("(?iu)(?:₡|¢|\\$|crc|usd)\\s?$");
    private static final Pattern MONEDA_DESPUES = Pattern.compile("(?iu)^\\s?(?:colones|crc|usd|d[oó]lares|i\\.?v\\.?i)");
    private static final Pattern CONTEXTO_CONTACTO = Pattern.compile(
        "(?iu)(?:sinpe|whats|wsp|\\bwa\\b|tel|cel|m[oó]vil|n[uú]mero|phone|llam|escrib|cuenta|iban|transf|dep[oó]sit|contact)");

    private static final Pattern MENCION_PAGO = Pattern.compile(
        "(?iu)(?:sinpe|transferencia|dep[oó]sito|iban|cuenta (?:bancaria|iban|cliente)|bank transfer|wire transfer|deposit)");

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
        String t = texto.replaceAll("\\p{Cf}", "");
        t = reemplazarEnlacesYCorreos(t);
        t = reemplazarIban(t);
        return reemplazarDigitos(t);
    }

    // ── Enlaces y correos ────────────────────────────────────────────────────

    private String reemplazarEnlacesYCorreos(String t) {
        Matcher m = TOKEN.matcher(t);
        StringBuilder sb = new StringBuilder(t.length());
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(revisarToken(m.group())));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private String revisarToken(String token) {
        if (token.indexOf('.') < 0) return token; // sin punto no hay dominio
        int ini = 0;
        int fin = token.length();
        while (ini < fin && PUNTUACION_BORDE.indexOf(token.charAt(ini)) >= 0) ini++;
        while (fin > ini && PUNTUACION_BORDE.indexOf(token.charAt(fin - 1)) >= 0) fin--;
        String reemplazo = reemplazoDe(token.substring(ini, fin));
        return reemplazo == null ? token : token.substring(0, ini) + reemplazo + token.substring(fin);
    }

    /** Reemplazo para un enlace o correo no permitido; null si el texto se deja igual. */
    private String reemplazoDe(String nucleo) {
        if (nucleo.isEmpty()) return null;
        int esquema = nucleo.indexOf("://");
        if (esquema > 0 && Character.isLetter(nucleo.charAt(0))) {
            return hostPermitido(host(nucleo)) ? null : ENLACE_OMITIDO;
        }
        int arroba = nucleo.lastIndexOf('@');
        if (arroba > 0) {
            String dominio = nucleo.substring(arroba + 1);
            if (!esDominio(dominio, true)) return null;
            return hostPermitido(dominio) ? null : DATO_OMITIDO;
        }
        String host = host(nucleo);
        boolean www = nucleo.regionMatches(true, 0, "www.", 0, 4);
        if (!www && !esDominio(host, false) && !esIpv4(host)) return null;
        return hostPermitido(host) ? null : ENLACE_OMITIDO;
    }

    /** Etiquetas de letras, dígitos o guiones separadas por puntos; el TLD debe ser conocido salvo en correos. */
    static boolean esDominio(String host, boolean cualquierTld) {
        String[] etiquetas = host.split("\\.", -1);
        if (etiquetas.length < 2) return false;
        for (String e : etiquetas) {
            if (e.isEmpty() || !e.chars().allMatch(c -> Character.isLetterOrDigit(c) || c == '-')) return false;
        }
        String tld = etiquetas[etiquetas.length - 1].toLowerCase(Locale.ROOT);
        if (cualquierTld) return tld.length() >= 2 && tld.chars().allMatch(Character::isLetter);
        return TLDS.contains(tld);
    }

    /** Cuatro grupos de 1 a 3 dígitos ASCII (una IP escrita sin http://). */
    static boolean esIpv4(String host) {
        String[] partes = host.split("\\.", -1);
        if (partes.length != 4) return false;
        for (String p : partes) {
            if (p.isEmpty() || p.length() > 3 || !p.chars().allMatch(c -> c >= '0' && c <= '9')) return false;
        }
        return true;
    }

    /** Host real de una URL: sin esquema, usuario, puerto ni ruta. "\" corta como en los navegadores. */
    static String host(String url) {
        int esquema = url.indexOf("://");
        String s = esquema >= 0 ? url.substring(esquema + 3) : url;
        int corte = indiceCorte(s);
        String autoridad = corte >= 0 ? s.substring(0, corte) : s;
        int arroba = autoridad.lastIndexOf('@');
        if (arroba >= 0) autoridad = autoridad.substring(arroba + 1);
        int puerto = autoridad.indexOf(':');
        if (puerto >= 0) autoridad = autoridad.substring(0, puerto);
        int fin = autoridad.length();
        while (fin > 0 && autoridad.charAt(fin - 1) == '.') fin--;
        return autoridad.substring(0, fin).toLowerCase(Locale.ROOT);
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

    // ── IBAN ─────────────────────────────────────────────────────────────────

    private static String reemplazarIban(String t) {
        Matcher m = INICIO_IBAN.matcher(t);
        StringBuilder sb = new StringBuilder(t.length());
        int copiado = 0;
        int desde = 0;
        while (desde < t.length() && m.find(desde)) {
            int fin = finIbanValido(t, m.start());
            if (fin < 0) {
                desde = m.start() + 1;
                continue;
            }
            sb.append(t, copiado, m.start()).append(DATO_OMITIDO);
            copiado = fin;
            desde = fin;
        }
        sb.append(t, copiado, t.length());
        return sb.toString();
    }

    /** Fin del IBAN más largo con dígito de control válido que empieza en {@code inicio}; -1 si no hay. */
    static int finIbanValido(String t, int inicio) {
        StringBuilder compacto = new StringBuilder(t.substring(inicio, inicio + 4));
        int j = inicio + 4;
        int mejor = -1;
        while (j < t.length() && compacto.length() < 34) {
            int k = j;
            char sep = t.charAt(k);
            if ((sep == ' ' || sep == '-') && k + 1 < t.length()) k++;
            char c = t.charAt(k);
            if (!esMayusculaODigitoAscii(c)) break;
            compacto.append(c);
            j = k + 1;
            boolean limite = j >= t.length() || !Character.isLetterOrDigit(t.charAt(j));
            if (limite && compacto.length() >= 15 && ibanValido(compacto.toString())) mejor = j;
        }
        return mejor;
    }

    private static boolean esMayusculaODigitoAscii(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
    }

    static boolean ibanValido(String candidato) {
        String s = candidato.replace(" ", "").replace("-", "");
        if (s.length() < 15 || s.length() > 34) return false;
        String reordenado = s.substring(4) + s.substring(0, 4);
        StringBuilder num = new StringBuilder();
        for (char c : reordenado.toCharArray()) {
            if (Character.isDigit(c)) num.append(c);
            else num.append(c - 'A' + 10);
        }
        return new BigInteger(num.toString()).mod(BigInteger.valueOf(97)).intValue() == 1;
    }

    // ── Teléfonos, SINPE y cuentas ───────────────────────────────────────────

    /** 8 o más dígitos con separadores cortos (espacio, punto, guion, paréntesis). */
    private static String reemplazarDigitos(String t) {
        StringBuilder sb = new StringBuilder(t.length());
        int copiado = 0;
        int i = 0;
        while (i < t.length()) {
            boolean empieza = Character.isDigit(t.charAt(i)) && (i == 0 || !Character.isDigit(t.charAt(i - 1)));
            if (!empieza) {
                i++;
                continue;
            }
            int inicio = i > 0 && t.charAt(i - 1) == '+' ? i - 1 : i;
            int[] fin = finDeNumero(t, i);
            if (fin[1] >= 8 && esDatoSensible(t, inicio, fin[0])) {
                sb.append(t, copiado, inicio).append(DATO_OMITIDO);
                copiado = fin[0];
            }
            i = fin[0];
        }
        sb.append(t, copiado, t.length());
        return sb.toString();
    }

    /** @return {fin exclusivo, cantidad de dígitos} del número que empieza en {@code i}. */
    static int[] finDeNumero(String t, int i) {
        int n = t.length();
        int j = i;
        int digitos = 0;
        while (j < n && Character.isDigit(t.charAt(j))) {
            j++;
            digitos++;
        }
        while (j < n) {
            int k = j;
            if (k < n && esEspacioDeLinea(t.charAt(k))) k++;
            if (k < n && ".-()".indexOf(t.charAt(k)) >= 0) k++;
            if (k < n && esEspacioDeLinea(t.charAt(k))) k++;
            if (k == j || k >= n || !Character.isDigit(t.charAt(k))) break;
            j = k;
            while (j < n && Character.isDigit(t.charAt(j))) {
                j++;
                digitos++;
            }
        }
        return new int[] {j, digitos};
    }

    /** Espacio o espacio duro, sin saltos de línea. */
    private static boolean esEspacioDeLinea(char c) {
        return Character.isSpaceChar(c);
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
        return pegadoALetra || precedidoDePalabraDeCodigo(antes);
    }

    static boolean precedidoDePalabraDeCodigo(String antes) {
        String a = antes.stripTrailing();
        if (a.endsWith("#") || a.endsWith("°")) return true;
        int fin = a.length();
        while (fin > 0 && (":.".indexOf(a.charAt(fin - 1)) >= 0 || Character.isWhitespace(a.charAt(fin - 1)))) fin--;
        int ini = fin;
        while (ini > 0 && Character.isLetter(a.charAt(ini - 1))) ini--;
        return PALABRAS_CODIGO.contains(a.substring(ini, fin).toLowerCase(Locale.ROOT));
    }
}
