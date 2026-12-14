package com.hotclick.service.garantia;

import com.hotclick.model.Pedido;
import com.hotclick.utils.Constants;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Set;

/**
 * Plazo de garantía contado desde la entrega del pedido. El valor por defecto (40 días) es el mismo que usa el
 * frontend ({@code DIAS_GARANTIA}); se puede cambiar con {@code hotclick.garantia.dias}.
 */
public final class GarantiaPlazo {

    public static final int DIAS_GARANTIA_DEFAULT = 40;

    private static final Set<String> ESTADOS_ENTREGADOS = Set.of(
        Constants.PEDIDO_ENTREGADO, Constants.PEDIDO_COMPLETADO);

    private GarantiaPlazo() {}

    /**
     * Fecha desde la que corre el plazo. {@code fecha_entrega_real} si existe; si no (pedidos entregados antes de
     * que se llenara), la fecha más tardía conocida del pedido: envío o, si no hay, la del pedido. Null si el pedido
     * todavía no fue entregado (el plazo no empezó).
     */
    public static LocalDate fechaBase(Pedido pedido) {
        if (pedido == null) return null;
        if (pedido.getFechaEntregaReal() != null) return pedido.getFechaEntregaReal();
        String estado = pedido.getEstadoPedido() != null ? pedido.getEstadoPedido().trim().toUpperCase(Locale.ROOT) : "";
        if (!ESTADOS_ENTREGADOS.contains(estado)) return null;
        if (pedido.getFechaEnvio() != null) return pedido.getFechaEnvio().toLocalDate();
        return pedido.getFechaPedido() != null ? pedido.getFechaPedido().toLocalDate() : null;
    }

    /**
     * Plazo efectivo de una solicitud: el mayor entre lo que promete el producto ({@code garantia_dias}) y el
     * mínimo legal configurado. Así el envío usa la misma regla que la lista de garantías del comprador (S-024).
     */
    public static int plazoEfectivo(int garantiaDiasProducto, int minimoLegal) {
        return Math.max(garantiaDiasProducto, minimoLegal);
    }

    /** true si ya pasaron más de {@code dias} días completos desde la fecha base. */
    public static boolean vencido(Pedido pedido, LocalDate hoy, int dias) {
        LocalDate base = fechaBase(pedido);
        return base != null && ChronoUnit.DAYS.between(base, hoy) > dias;
    }
}
