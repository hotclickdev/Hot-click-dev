package com.hotclick.utils;

/**
 * Reglas alineadas con {@code barcodeHid.ts} en el frontend: trim y mínimo 4 caracteres.
 */
public final class BarcodeNormalizer {

    private static final int MIN_LENGTH = 4;

    private BarcodeNormalizer() {}

    /** Trim, quita espacios/guiones; null si vacío o longitud &lt; 4. */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String codigo = raw.trim().replace(" ", "").replace("-", "");
        if (codigo.isEmpty() || codigo.length() < MIN_LENGTH) {
            return null;
        }
        return codigo;
    }

    private static final InputSanitizer SANITIZER = new InputSanitizer();

    /**
     * Código tal como queda guardado en el producto: {@code normalize(cleanWithLimit(raw, 50))}.
     * Lo usan el mapper al guardar y el dedupe del bulk, para comparar siempre la misma clave.
     */
    public static String paraGuardar(String raw) {
        return normalize(SANITIZER.cleanWithLimit(raw, 50));
    }
}
