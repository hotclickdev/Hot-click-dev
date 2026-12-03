package com.hotclick.service.extraccion;

import com.hotclick.service.ExtraccionService;

import java.util.List;
import java.util.Locale;

/** Utilidades compartidas por los extractores de precio. */
final class ExtraccionPrecioTextUtils {

    static final String USER_AGENT_DESKTOP =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36";

    private ExtraccionPrecioTextUtils() {}

    static Integer parsearPrecio(String texto) {
        try {
            String limpio = texto.replaceAll("[^0-9.,]", "").trim();
            if (limpio.isEmpty()) return null;
            // Normalizar: si tiene coma como decimal (12,99) → 12.99
            if (limpio.matches("\\d+,\\d{2}")) limpio = limpio.replace(",", ".");
            else limpio = limpio.replace(",", "");
            return (int) Double.parseDouble(limpio);
        } catch (NumberFormatException e) {
            return null;
        }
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
