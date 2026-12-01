package com.hotclick.controller;

import com.hotclick.service.storage.StorageUrlHelper;

import java.net.URI;

/**
 * Path relativo permitido para el proxy de imágenes S3.
 * Rechaza traversal, schemes y query/fragment que podrían redirigir el fetch.
 */
public final class ImageProxyPaths {

    /** Largo máximo de la key: las nuestras son carpeta + UUID + extensión. */
    static final int MAX_LARGO_PATH = 300;

    /**
     * Anchos que sirve el proxy. Un pedido se redondea hacia arriba al siguiente de la lista, así
     * no se puede pedir un ancho distinto por request (romper la caché de nginx o del navegador y
     * forzar un resize nuevo cada vez). Tienen que coincidir con {@code ANCHOS_PROXY} del frontend.
     */
    static final int[] ANCHOS = {80, 160, 240, 320, 480, 640, 800, 960, 1200};

    /**
     * Calidades JPEG que sirve el proxy. Igual que con los anchos: un {@code q} libre (10–100)
     * daría 91 variantes por key y ancho para saltarse la caché y forzar un resize por request.
     */
    static final int[] CALIDADES = {60, 70, 80, 85, 90};

    private ImageProxyPaths() {}

    public static boolean esSeguro(String p) {
        if (p == null || p.isBlank() || p.length() > MAX_LARGO_PATH) return false;
        if (p.contains("..") || p.startsWith("/") || p.startsWith("\\")) return false;
        if (p.contains("://") || p.contains("?") || p.contains("#") || p.contains("@")) return false;
        if (p.indexOf(':') >= 0 || p.indexOf('\\') >= 0) return false;
        // '%' permitiría "%2e%2e/" (traversal codificado que el storage decodifica del otro lado).
        if (p.indexOf('%') >= 0) return false;
        for (int i = 0; i < p.length(); i++) {
            char c = p.charAt(i);
            if (c <= ' ' || c == 0x7F) return false;
        }
        return true;
    }

    public static boolean hostPermitido(String imageUrl, String s3PublicUrl) {
        try {
            String fetchedHost = URI.create(imageUrl).getHost();
            String allowedHost = URI.create(s3PublicUrl).getHost();
            return fetchedHost != null && fetchedHost.equalsIgnoreCase(allowedHost);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * El host solo no alcanza: en OCI el host de Object Storage es compartido por todos los
     * tenants. La URL del fetch tiene que quedar debajo del prefijo configurado
     * ({@code /n/<ns>/b/<bucket>/o/}), es decir, dentro de nuestro bucket.
     */
    public static boolean dentroDelBucket(String imageUrl, String s3PublicUrl) {
        if (imageUrl == null || s3PublicUrl == null || s3PublicUrl.isBlank()) return false;
        String prefijo = StorageUrlHelper.sinBarraFinal(s3PublicUrl) + "/";
        return hostPermitido(imageUrl, s3PublicUrl) && imageUrl.startsWith(prefijo);
    }

    /** Redondea hacia arriba al siguiente ancho permitido (0 = sin redimensionar). */
    public static int anchoPermitido(Integer pedido) {
        if (pedido == null || pedido <= 0) return 0;
        for (int a : ANCHOS) {
            if (pedido <= a) return a;
        }
        return ANCHOS[ANCHOS.length - 1];
    }

    /** Redondea hacia abajo a la calidad permitida más cercana (mínimo la primera de la lista). */
    public static int calidadPermitida(int pedida) {
        int elegida = CALIDADES[0];
        for (int c : CALIDADES) {
            if (pedida >= c) elegida = c;
        }
        return elegida;
    }
}
