package com.hotclick.utils;

import java.util.Objects;

/**
 * N-031: topes de precio y stock de un producto. Los montos son {@code Integer} en colones: sin tope, un precio
 * cercano al máximo del entero desborda los totales. El formulario usa los mismos valores
 * ({@code frontend/src/utils/limitesProducto.ts}): si cambia uno, cambia el otro.
 */
public final class LimitesProducto {

    public static final int PRECIO_MAX = 50_000_000;
    public static final int STOCK_MAX = 1_000_000;

    public static final String MSG_STOCK_MAX = "El stock no puede superar 1.000.000 de unidades";
    public static final String MSG_SIN_DECIMALES = "Los precios y el stock van en números enteros, sin decimales";

    private LimitesProducto() {}

    /**
     * Rechaza un precio por encima del tope. Si es el mismo que el producto ya tenía guardado se deja pasar:
     * un producto anterior a esta regla se puede seguir editando (nombre, fotos) sin tocar su precio.
     */
    public static void exigirPrecio(String campo, Integer nuevo, Integer guardado) {
        if (nuevo == null || nuevo <= PRECIO_MAX || Objects.equals(nuevo, guardado)) return;
        throw new IllegalArgumentException("El " + campo + " no puede superar ₡50.000.000");
    }

    /** Stock total resultante, tanto del alta como de una edición que lo sube. */
    public static void exigirStock(long stock) {
        if (stock > STOCK_MAX) throw new IllegalArgumentException(MSG_STOCK_MAX);
    }
}
