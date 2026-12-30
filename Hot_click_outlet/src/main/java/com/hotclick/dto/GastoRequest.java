package com.hotclick.dto;

import com.hotclick.validation.HttpsUrl;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Cuerpo de {@code POST} y {@code PUT /api/gastos}. Solo trae lo que el negocio puede fijar: el negocio, quien lo
 * registra y el id salen de la sesión, nunca del cuerpo (lo que no esté aquí se ignora).
 *
 * <p>En el PUT un campo ausente o null no cambia el gasto; en categoría, notas y comprobante, un texto vacío lo quita.
 */
public record GastoRequest(
    @Size(max = 200, message = "El concepto es demasiado largo") String concepto,
    @Positive(message = "El monto debe ser mayor que cero")
    @Max(value = GastoRequest.MONTO_MAXIMO, message = "El monto es demasiado alto") Integer monto,
    @Size(max = 50, message = "La categoría es demasiado larga") String categoria,
    @Size(max = 2000, message = "Las notas son demasiado largas") String notas,
    @Size(max = 500, message = "La dirección del comprobante es demasiado larga") @HttpsUrl String comprobanteUrl,
    LocalDate fecha
) {

    /** ₡100 millones: por encima es casi seguro un error de digitación, y deja margen de sobra para sumar sin desbordar. */
    public static final int MONTO_MAXIMO = 100_000_000;
}
