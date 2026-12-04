package com.hotclick.service.storage;

import java.util.Locale;
import java.util.Map;

/**
 * Extensiones, content-types y URL pública de S3.
 * Extraído bit-idéntico de SupabaseStorageService — no cambia comportamiento.
 */
public final class StorageUrlHelper {

    public static final Map<String, String> ALLOWED_EXTENSIONS = Map.of(
        "jpg",  "image/jpeg",
        "jpeg", "image/jpeg",
        "png",  "image/png",
        "webp", "image/webp",
        "gif",  "image/gif",
        "avif", "image/avif"
    );

    private StorageUrlHelper() {}

    public static String extensionDesdeContentType(String contentType) {
        if (contentType == null) return null;
        String base = contentType.toLowerCase(Locale.ROOT).split(";")[0].trim();
        return switch (base) {
            case "image/jpeg" -> "jpg";
            case "image/png"  -> "png";
            case "image/webp" -> "webp";
            case "image/gif"  -> "gif";
            case "image/avif" -> "avif";
            default -> null;
        };
    }

    /** Content-Type de imagen para servir un archivo propio (por extensión permitida); octet-stream si no. */
    public static String contentTypeImagen(String nombreOClave) {
        String ct = ALLOWED_EXTENSIONS.get(obtenerExtension(nombreOClave));
        return ct == null ? "application/octet-stream" : ct;
    }

    public static String obtenerExtension(String filename) {
        if (filename == null || !filename.contains(".")) return "";
        String ext = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT).trim();
        return ext.isEmpty() ? "" : ext;
    }

    public static String urlPublica(String publicUrl, String path) {
        String base = sinBarraFinal(publicUrl);
        String ruta = path == null ? "" : path.replaceFirst("^/+", "");
        return base + "/" + ruta;
    }

    /** Quita las barras finales de una URL base (para concatenar con un solo "/"). */
    public static String sinBarraFinal(String url) {
        if (url == null) return "";
        int end = url.length();
        while (end > 0 && url.charAt(end - 1) == '/') end--;
        return url.substring(0, end);
    }
}
