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

    /**
     * Pedido de envío propio con costo 0 aunque la bodega cobre un viaje: es el 2.º paquete del mismo negocio
     * (el viaje se cobra una sola vez, en el primer paquete). No es «gratis»: así lo dicen correos y resúmenes.
     */
    public static boolean viajeCobradoEnOtroPaquete(Pedido pedido) {
        if (!esEntregaPropia(pedido)) return false;
        if (pedido.getCostoEnvio() != null && pedido.getCostoEnvio() > 0) return false;
        try {
            return tarifa(pedido.getBodega()) > 0;
        } catch (RuntimeException e) { // proxy lazy sin sesión: ante la duda no se afirma «gratis»
            return true;
        }
    }

    /**
     * Ajuste que se le acredita al negocio por el envío propio cuando ONVO retuvo su comisión sobre el total cobrado:
     * {@code redondeo(feePct × envío / 100)} en colones (mitad hacia arriba). Sin envío o sin porcentaje: 0.
     */
    public static long ajusteComisionEnvio(java.math.BigDecimal feePct, long envioCrc) {
        if (feePct == null || feePct.signum() <= 0 || envioCrc <= 0) return 0L;
        return feePct.multiply(java.math.BigDecimal.valueOf(envioCrc))
            .divide(java.math.BigDecimal.valueOf(100), 0, java.math.RoundingMode.HALF_UP).longValueExact();
    }

    /** Valida el método de un paquete: el envío propio solo si la bodega de origen lo tiene activado. */
    public static void exigirHabilitado(String metodoEnvio, Bodega bodega) {
        if (esMetodo(metodoEnvio) && (bodega == null || !Boolean.TRUE.equals(bodega.getEnvioPropio()))) {
            throw new IllegalStateException("Este negocio ya no ofrece envío propio. Volvé al paso de entrega, elegí otro método de envío y el total se actualiza.");
        }
    }
}
