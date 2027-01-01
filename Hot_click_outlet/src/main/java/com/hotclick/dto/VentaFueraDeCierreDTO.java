package com.hotclick.dto;

import java.time.LocalDateTime;

/** Cobro QR confirmado después de que su turno de caja ya estaba cerrado: no entró en el cuadre de ese cierre. */
public record VentaFueraDeCierreDTO(Long turnoId, LocalDateTime fechaCierre, LocalDateTime fechaPago,
                                    String metodoPago, Integer monto, String numeroPedido) {
}
