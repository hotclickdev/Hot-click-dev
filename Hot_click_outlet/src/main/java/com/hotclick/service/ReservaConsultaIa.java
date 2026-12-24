package com.hotclick.service;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Una consulta de IA ya reservada en la cuota. Si la IA no responde se devuelve con {@link #devolver()}; si la
 * respuesta llegó al usuario se marca con {@link #marcarEntregada()} y ya no se puede devolver.
 * Seguro entre hilos: la devolución ocurre a lo sumo una vez por reserva (no hay doble devolución).
 */
public final class ReservaConsultaIa {

    private final AiQuotaService cuota;
    private final Long empresaId;
    private final AtomicBoolean cerrada = new AtomicBoolean(false);

    public ReservaConsultaIa(AiQuotaService cuota, Long empresaId) {
        this.cuota = cuota;
        this.empresaId = empresaId;
    }

    /** La respuesta ya salió hacia el usuario: la consulta queda gastada. */
    public void marcarEntregada() {
        cerrada.set(true);
    }

    /** @return true si esta llamada devolvió la consulta; false si ya estaba entregada o devuelta. */
    public boolean devolver() {
        if (!cerrada.compareAndSet(false, true)) return false;
        try {
            return cuota.devolverConsulta(empresaId);
        } catch (RuntimeException e) {
            // Devolver es de mejor esfuerzo: nunca debe tapar el error original de la IA.
            return false;
        }
    }
}
