package com.hotclick.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.LocalDate;
import java.util.List;

/**
 * Cuerpo de {@code POST /api/pedidos}: solo lo que la persona captura. Precios, costos, totales, estados, origen,
 * marcas de stock y el resto del pedido los decide el servidor.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CrearPedidoRequest(
        String metodoPago,
        String metodoEnvio,
        Referencia usuarioFinal,
        Referencia bodega,
        List<@Valid Item> items,
        @PositiveOrZero(message = "El costo de envío no puede ser negativo")
        @Max(value = MAX_COSTO_ENVIO, message = "El costo de envío es demasiado alto") Integer costoEnvio,
        String notas,
        String clienteNombre,
        String clienteTel,
        String direccionEntrega,
        LocalDate fechaEntregaEstimada) {

    public static final int MAX_CANTIDAD = 1_000_000;
    public static final int MAX_COSTO_ENVIO = 100_000_000;

    /** Objeto del que solo se toma el id; el servidor lo vuelve a leer y comprueba que sea del negocio. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Referencia(Long id) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Item(
            Referencia producto,
            @NotNull(message = "La cantidad es requerida")
            @Min(value = 1, message = "La cantidad debe ser al menos 1")
            @Max(value = MAX_CANTIDAD, message = "La cantidad es demasiado alta") Integer cantidad) {}
}
