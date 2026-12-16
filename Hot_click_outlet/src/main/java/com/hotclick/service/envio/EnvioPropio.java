package com.hotclick.service.envio;

import com.hotclick.model.Bodega;
import com.hotclick.model.Pedido;
import com.hotclick.utils.Constants;

/**
 * Envío propio del negocio: la bodega entrega ella misma sus pedidos y fija la tarifa por viaje (₡0 = gratis).
 * El monto sale siempre de la bodega, en el servidor; el cliente nunca manda el costo.
 */
public final class EnvioPropio {

    /** Tope razonable por viaje: evita un cobro absurdo por error de digitación (₡100.000). */
    public static final int TARIFA_MAXIMA_CRC = 100_000;

    private EnvioPropio() {}

    public static boolean esMetodo(String metodoEnvio) {
        return Constants.ENVIO_PROPIO_NEGOCIO.equals(metodoEnvio);
    }

    /** El pedido lo entrega el negocio: no entra a las rutas ni al repartidor de HotClick. */
    public static boolean esEntregaPropia(Pedido pedido) {
        return pedido != null && esMetodo(pedido.getMetodoEnvio());
    }

    /** Tarifa vigente de la bodega: 0 si no tiene envío propio, nunca negativa. */
    public static int tarifa(Bodega bodega) {
        if (bodega == null || !Boolean.TRUE.equals(bodega.getEnvioPropio())) return 0;
        Integer t = bodega.getEnvioPropioTarifaCrc();
        return t == null ? 0 : Math.max(0, Math.min(t, TARIFA_MAXIMA_CRC));
    }

    /**
     * Tarifa que escribió el negocio (texto del formulario). Vacío = ₡0 (gratis). Entero entre 0 y el tope;
     * si no, IllegalArgumentException (→ 400).
     */
    public static int parsearTarifa(String texto) {
        if (texto == null || texto.isBlank()) return 0;
        int valor;
        try {
            valor = Integer.parseInt(texto.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("La tarifa del envío tiene que ser un monto en colones sin decimales.");
        }
        if (valor < 0 || valor > TARIFA_MAXIMA_CRC) {
            throw new IllegalArgumentException("La tarifa del envío tiene que estar entre ₡0 y ₡" + TARIFA_MAXIMA_CRC + ".");
        }
        return valor;
    }

    /** Valida el método de un paquete: el envío propio solo si la bodega de origen lo tiene activado. */
    public static void exigirHabilitado(String metodoEnvio, Bodega bodega) {
        if (esMetodo(metodoEnvio) && (bodega == null || !Boolean.TRUE.equals(bodega.getEnvioPropio()))) {
            throw new IllegalStateException("Este negocio no tiene habilitado el envío propio.");
        }
    }
}
