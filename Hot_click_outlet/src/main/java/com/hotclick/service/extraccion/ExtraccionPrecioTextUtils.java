package com.hotclick.service.extraccion;

import com.hotclick.service.ExtraccionService;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;

/** Utilidades compartidas por los extractores de precio. */
final class ExtraccionPrecioTextUtils {

    static final String USER_AGENT_DESKTOP =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36";

    private ExtraccionPrecioTextUtils() {}

    private static final java.util.regex.Pattern GRUPO_NUMERICO =
        java.util.regex.Pattern.compile("(?:(?<![\\p{L}\\d.,])[.,])?\\d++(?:[.,]\\d++)*+");

    static Integer parsearPrecio(String texto) {
        if (texto == null) return null;
        // "1 299,99": el espacio entre grupos de tres cifras es separador de miles.
        Matcher m = GRUPO_NUMERICO.matcher(texto.replaceAll("(?<=\\d)[\\s\\u00A0\\u202F](?=\\d{3}(?!\\d))", ""));
        if (!m.find()) return null;
        // Se toma el primer monto (soporta rangos "12.99 - 24.99") en vez de juntar todos los números.
        String grupo = m.group();
        if (grupo.startsWith(".") || grupo.startsWith(",")) return 0; // "$.99": solo centavos
        try {
            int corte = indiceDecimal(grupo);
            String entero = corte >= 0 ? grupo.substring(0, corte).replaceAll("[.,]", "") : grupo.replaceAll("[.,]", "");
            long valor = Long.parseLong(entero);
            return valor > Integer.MAX_VALUE ? null : (int) valor;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Índice del separador decimal en el monto, o -1 si todos los separadores son de miles.
     * Reglas: con punto y coma el último es decimal; con un solo tipo, si se repite son miles y
     * si aparece una vez son miles solo cuando le siguen exactamente 3 cifras y antes hay 1 a 3 que no son puros ceros.
     */
    private static int indiceDecimal(String grupo) {
        int ultimoPunto = grupo.lastIndexOf('.');
        int ultimaComa = grupo.lastIndexOf(',');
        if (ultimoPunto >= 0 && ultimaComa >= 0) return Math.max(ultimoPunto, ultimaComa);
        char separador = ultimoPunto >= 0 ? '.' : ',';
        String sinEsp = grupo;
        int primero = sinEsp.indexOf(separador);
        if (primero < 0) return -1;
        if (primero != sinEsp.lastIndexOf(separador)) return -1;
        boolean tresCifras = sinEsp.length() - primero - 1 == 3;
        boolean anteriorDeMiles = primero <= 3 && !sinEsp.substring(0, primero).matches("0+");
        return (tresCifras && anteriorDeMiles) ? -1 : primero;
    }

    static String extraerNombreFuente(String url) {
        try {
            String host = new java.net.URI(url).getHost();
            return host != null ? host.replaceFirst("^www\\.", "") : url;
        } catch (Exception e) {
            return url.length() > 50 ? url.substring(0, 50) : url;
        }
    }

    static int calcularPromedio(List<ExtraccionService.PrecioExtraido> precios) {
        return (int) precios.stream()
            .mapToInt(p -> p.precioCrc)
            .average()
            .orElse(0);
    }

    private static final java.util.Set<String> TIENDAS = java.util.Set.of(
        "amazon", "ebay", "walmart", "tiendamia", "encuentra24", "crautos", "linio",
        "alibaba", "aliexpress", "mercadolibre", "bestbuy", "newegg");

    /**
     * Hallazgo 4: se compara contra las etiquetas del host (no por subcadena de toda la URL), así
     * {@code http://10.0.0.1/?amazon} ya no pasa. El bloqueo de red interna lo hace ScrapingClient.
     */
    static boolean esUrlEcommerce(String url) {
        if (url == null) return false;
        try {
            java.net.URI uri = new java.net.URI(url.trim());
            String esquema = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!esquema.equals("http") && !esquema.equals("https")) return false;
            String host = uri.getHost();
            if (host == null) return false;
            for (String etiqueta : host.toLowerCase(Locale.ROOT).split("\\.")) {
                if (TIENDAS.contains(etiqueta)) return true;
            }
            return false;
        } catch (java.net.URISyntaxException e) {
            return false;
        }
    }
}
