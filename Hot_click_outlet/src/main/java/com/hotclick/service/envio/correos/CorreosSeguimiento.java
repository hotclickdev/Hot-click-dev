package com.hotclick.service.envio.correos;

import java.time.LocalDateTime;

/**
 * Lo que Correos dice de una guía. {@code fechaEntrega} solo tiene sentido con {@link Estado#ENTREGADO}; sin fecha no
 * hay evidencia de entrega y el pedido no se cierra.
 */
public record CorreosSeguimiento(Estado estado, LocalDateTime fechaEntrega) {

    public enum Estado {
        /** Correos registra la entrega al destinatario. */
        ENTREGADO,
        /** En camino, en sucursal o con aviso de visita: todavía no se entregó. */
        EN_TRANSITO,
        /** Devuelto al remitente: nunca cuenta como entrega. */
        DEVUELTO,
        /** Guía desconocida, sin respuesta o sin integración: no se decide nada. */
        SIN_DATOS
    }

    public CorreosSeguimiento {
        if (estado == null) estado = Estado.SIN_DATOS;
    }

    public static CorreosSeguimiento sinDatos() {
        return new CorreosSeguimiento(Estado.SIN_DATOS, null);
    }
}
