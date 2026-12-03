package com.hotclick.service.moderacion;

import java.util.Map;

/**
 * Lo que devolvió un proveedor de moderación para una imagen.
 *
 * @param proveedor   nombre corto ("claude", "safesearch")
 * @param configurado false si no hay llave: el proveedor no se tiene en cuenta
 * @param ok          false si hubo error, timeout o respuesta ilegible
 * @param puntajes    categoría → puntaje de 0 a 1 (SafeSearch convierte su probabilidad a número)
 * @param detalle     motivo corto del proveedor o del error, sin datos personales
 */
public record ResultadoProveedor(String proveedor, boolean configurado, boolean ok,
                                 Map<String, Double> puntajes, String detalle) {

    public static ResultadoProveedor sinConfigurar(String proveedor) {
        return new ResultadoProveedor(proveedor, false, false, Map.of(), "sin llave configurada");
    }

    public static ResultadoProveedor error(String proveedor, String detalle) {
        return new ResultadoProveedor(proveedor, true, false, Map.of(), detalle);
    }

    public double puntaje(String categoria) {
        Double v = puntajes == null ? null : puntajes.get(categoria);
        return v == null ? 0.0 : v;
    }
}
