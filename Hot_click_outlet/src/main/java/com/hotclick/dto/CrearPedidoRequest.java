package com.hotclick.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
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
        List<Item> items,
        @PositiveOrZero(message = "El costo de envío no puede ser negativo") Integer costoEnvio,
        String notas,
        String clienteNombre,
        String clienteTel,
        String direccionEntrega,
        LocalDate fechaEntregaEstimada) {

    /** Objeto del que solo se toma el id; el servidor lo vuelve a leer y comprueba que sea del negocio. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Referencia(Long id) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Item(Referencia producto, Integer cantidad) {}
}
