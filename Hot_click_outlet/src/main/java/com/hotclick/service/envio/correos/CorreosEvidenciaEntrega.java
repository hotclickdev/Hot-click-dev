package com.hotclick.service.envio.correos;

import java.time.LocalDateTime;

/**
 * Cuándo el rastreo de Correos alcanza como prueba de entrega. Solo cuenta {@link CorreosSeguimiento.Estado#ENTREGADO}
 * con fecha de entrega, y esa fecha tiene que ser creíble: no en el futuro y no antes del día en que se despachó.
 * En tránsito, devuelto, sin datos o sin fecha → no se cierra.
 */
public final class CorreosEvidenciaEntrega {

    private CorreosEvidenciaEntrega() {}

    public static boolean hayEvidencia(CorreosSeguimiento seguimiento, LocalDateTime fechaEnvio, LocalDateTime ahora) {
        if (seguimiento == null || seguimiento.estado() != CorreosSeguimiento.Estado.ENTREGADO) return false;
        LocalDateTime entrega = seguimiento.fechaEntrega();
        if (entrega == null || entrega.isAfter(ahora)) return false;
        return fechaEnvio == null || !entrega.toLocalDate().isBefore(fechaEnvio.toLocalDate());
    }
}
