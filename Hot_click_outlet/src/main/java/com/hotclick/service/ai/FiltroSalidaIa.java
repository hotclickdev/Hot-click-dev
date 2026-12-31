package com.hotclick.service.ai;

import com.hotclick.utils.SoporteTelefono;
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

    /** Nota sin enlace (cuando no se conoce la ruta de pago). Nunca lleva datos de pago. */
    public static final String NOTA_PAGO =
        "Para pagar, usá el checkout de HotClick: ahí elegís cómo pagar. Nunca le pagués directo a una persona.";
    public static final String NOTA_PAGO_EN =
        "To pay, use HotClick checkout: you choose how to pay there. Never pay a person directly.";

    /**
     * Lo que el filtro sabe de la conversación con un comprador.
     *
     * @param whatsappTienda  único número que puede salir (el de atención de la tienda); null o vacío ⇒ ninguno
     * @param enlacePago      enlace directo al checkout de hotclick.lat que lleva la nota de pago; null ⇒ nota sin enlace
     * @param mensajeComprador último mensaje del comprador, para detectar que quiere pagar
     */
    public record Contexto(String whatsappTienda, String enlacePago, String mensajeComprador) {
        public static final Contexto NINGUNO = new Contexto(null, null, null);
    }

    /** Nota de pago: manda directo al enlace de pago; nunca muestra datos de pago. */
    public static String notaPago(boolean ingles, String enlacePago) {
        if (enlacePago == null || enlacePago.isBlank()) return ingles ? NOTA_PAGO_EN : NOTA_PAGO;
        return ingles
            ? "To pay, add the product to your cart and then open HotClick checkout: " + enlacePago
                + " — you choose how to pay there. Never pay a person directly."
            : "Para pagar, agregá el producto al carrito y después entrá al checkout de HotClick: " + enlacePago
                + " — ahí elegís cómo pagar. Nunca le pagués directo a una persona.";
    }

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

    /**
     * Correo escrito con palabras para esquivar el filtro: «ventas arroba tienda punto com», «ventas [at] tienda [dot] com».
     * Exige la palabra de arroba («arroba» o at/arroba entre corchetes/paréntesis), así que precios y números no
     * se tocan. Todas las repeticiones están acotadas: sin ReDoS.
     */
    private static final Pattern CORREO_EN_PALABRAS = Pattern.compile(
        "(?iu)(?<![\\p{L}\\p{N}])[\\p{L}\\p{N}._%+-]{1,64}\\s{0,3}"
            + "(?:[\\[({]\\s{0,2}(?:at|arroba)\\s{0,2}[\\])}]|\\barroba\\b)\\s{0,3}"
            + "[\\p{L}\\p{N}-]{1,63}"
            + "(?:(?:\\s{0,3}(?:[\\[({]\\s{0,2}(?:dot|punto)\\s{0,2}[\\])}]|\\bpunto\\b|\\bdot\\b)\\s{0,3}|\\.)"
            + "[\\p{L}\\p{N}-]{1,63}){1,4}");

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

    /**
     * Palabras de pago que, cerca del WhatsApp de la tienda, hacen que se quite: ese número es
     * solo para atención, nunca para pagar.
     */
    private static final Pattern PAGO_CERCA = Pattern.compile(
        "(?iu)(?:sinpe|transf|dep[oó]sit|iban|cuenta|abon|pay|\\bpag(?!in)\\p{L}*)");

    /** El comprador quiere pagar o pregunta cómo. */
    private static final Pattern INTENCION_PAGO = Pattern.compile(
        "(?iu)(?:sinpe|transfer|dep[oó]sit|tarjeta|checkout|\\bpay|\\bpag(?!in)\\p{L}*)");

    private static final String WA_ME = "wa.me";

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
        return filtrarParaComprador(texto, ingles, Contexto.NINGUNO);
    }

    /**
     * Como {@link #filtrarParaComprador(String, boolean)}, pero deja pasar el WhatsApp de atención
     * de la tienda (solo lejos de palabras de pago) y, si se habló de pagar, agrega la nota con el
     * enlace directo al checkout.
     */
    public String filtrarParaComprador(String texto, boolean ingles, Contexto ctx) {
        String wa = ctx == null ? null : ctx.whatsappTienda();
        String enlace = ctx == null ? null : ctx.enlacePago();
        String filtrado = filtrarSinNota(texto, wa);
        if (filtrado == null || !requiereNotaPago(texto, ctx)) return filtrado;
        return filtrado.stripTrailing() + "\n\n" + notaPago(ingles, enlace);
    }

    /** true si el texto menciona un medio de pago y no remite ya al checkout. */
    /** El comprador pregunta cómo pagar (SINPE, transferencia, tarjeta, "pagarte"...). */
    public static boolean quierePagar(String mensaje) {
        return mensaje != null && INTENCION_PAGO.matcher(mensaje).find();
    }

    public static boolean requiereNotaPago(String texto) {
        if (texto == null || texto.isBlank()) return false;
        return MENCION_PAGO.matcher(texto).find() && !texto.toLowerCase(Locale.ROOT).contains("checkout");
    }

    /**
     * Con enlace de pago: la nota va si la respuesta menciona un medio de pago o si el comprador
     * quiere pagar, salvo que la respuesta ya traiga el enlace. Sin enlace: {@link #requiereNotaPago(String)}.
     */
    public static boolean requiereNotaPago(String respuesta, Contexto ctx) {
        if (ctx == null || ctx.enlacePago() == null || ctx.enlacePago().isBlank()) return requiereNotaPago(respuesta);
        String r = respuesta == null ? "" : respuesta;
        if (r.contains(ctx.enlacePago())) return false;
        boolean quierePagar = ctx.mensajeComprador() != null && INTENCION_PAGO.matcher(ctx.mensajeComprador()).find();
        return MENCION_PAGO.matcher(r).find() || quierePagar;
    }

    String filtrarSinNota(String texto) {
        return filtrarSinNota(texto, null);
    }

    /** @param whatsappTienda único número que puede quedar (lejos de palabras de pago); null ⇒ ninguno */
    public String filtrarSinNota(String texto, String whatsappTienda) {
        if (texto == null || texto.isEmpty()) return texto;
        String wa = SoporteTelefono.digitosWa(whatsappTienda);
        // Sin caracteres invisibles (U+200B, U+2060…) que partan un número o un dominio.
        String t = texto.replaceAll("\\p{Cf}", "");
        t = CORREO_EN_PALABRAS.matcher(t).replaceAll(Matcher.quoteReplacement(DATO_OMITIDO));
        t = reemplazarEnlacesYCorreos(t, wa);
        t = reemplazarIban(t);
        return reemplazarDigitos(t, wa);
    }

    // ── WhatsApp de la tienda ────────────────────────────────────────────────

    /** true si {@code numero} es el WhatsApp de la tienda y no hay palabras de pago cerca. */
    static boolean esWhatsappTiendaPermitido(String t, int inicio, int fin, String numero, String waTienda) {
        if (waTienda == null || waTienda.length() < 8) return false;
        if (!waTienda.equals(SoporteTelefono.digitosWa(numero))) return false;
        return !hayPagoCerca(t, inicio, fin);
    }

    /** Palabras de pago en la misma línea, hasta 80 caracteres antes o 60 después. */
    static boolean hayPagoCerca(String t, int inicio, int fin) {
        int desde = Math.max(0, inicio - 80);
        int nl = t.lastIndexOf('\n', inicio - 1);
        if (nl >= desde) desde = nl + 1;
        int hasta = Math.min(t.length(), fin + 60);
        int nl2 = t.indexOf('\n', fin);
        if (nl2 >= 0 && nl2 < hasta) hasta = nl2;
        return PAGO_CERCA.matcher(t.substring(desde, inicio) + " " + t.substring(fin, hasta)).find();
    }

    // ── Enlaces y correos ────────────────────────────────────────────────────

    private String reemplazarEnlacesYCorreos(String t, String waTienda) {
        Matcher m = TOKEN.matcher(t);
        StringBuilder sb = new StringBuilder(t.length());
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(revisarToken(t, m.start(), m.group(), waTienda)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private String revisarToken(String t, int pos, String token, String waTienda) {
        if (token.indexOf('.') < 0) return token; // sin punto no hay dominio
        int ini = 0;
        int fin = token.length();
        while (ini < fin && PUNTUACION_BORDE.indexOf(token.charAt(ini)) >= 0) ini++;
        while (fin > ini && PUNTUACION_BORDE.indexOf(token.charAt(fin - 1)) >= 0) fin--;
        String nucleo = token.substring(ini, fin);
        if (esEnlaceWhatsappTienda(t, pos + ini, pos + fin, nucleo, waTienda)) return token;
        String reemplazo = reemplazoDe(nucleo);
        return reemplazo == null ? token : token.substring(0, ini) + reemplazo + token.substring(fin);
    }

    /**
     * {@code https://wa.me/<número de la tienda>} (con o sin esquema), lejos de palabras de pago.
     * Sin {@code ?text=} ni otra ruta: ahí se podría colar un texto de pago.
     */
    private static boolean esEnlaceWhatsappTienda(String t, int ini, int fin, String nucleo, String waTienda) {
        if (waTienda == null || waTienda.isEmpty()) return false;
        String s = nucleo.regionMatches(true, 0, "https://", 0, 8) ? nucleo.substring(8) : nucleo;
        if (!s.regionMatches(true, 0, WA_ME + "/", 0, WA_ME.length() + 1)) return false;
        String ruta = s.substring(WA_ME.length() + 1);
        if (ruta.isEmpty() || !ruta.chars().allMatch(c -> c >= '0' && c <= '9')) return false;
        return esWhatsappTiendaPermitido(t, ini, fin, ruta, waTienda);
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
    private static String reemplazarDigitos(String t, String waTienda) {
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
            if (fin[1] >= 8 && esDatoSensible(t, inicio, fin[0])
                && !esWhatsappTiendaPermitido(t, inicio, fin[0], t.substring(inicio, fin[0]), waTienda)) {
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
