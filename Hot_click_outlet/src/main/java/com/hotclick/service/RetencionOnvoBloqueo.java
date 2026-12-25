package com.hotclick.service;

import com.hotclick.repository.PedidoRetencionOnvoRepository;
import jakarta.persistence.EntityManager;

/**
 * B1: toma el bloqueo de escritura de la fila de retención ONVO de un pedido y RELEE su estado.
 *
 * <p>Si la entidad ya estaba cargada en el contexto de persistencia (p. ej. por {@code acreditarVentaEnTransaccion},
 * que lee la retención sin bloqueo), la consulta con bloqueo devuelve esa instancia sin refrescarla y el estado
 * quedaría viejo: por eso se hace {@code refresh} una vez que el bloqueo está tomado.
 *
 * <p>Orden de bloqueos en todo el sistema (para evitar ciclos): pedido(s) por id ascendente, retención, billetera.
 * Dura hasta el commit de la transacción que llama.
 */
public final class RetencionOnvoBloqueo {
    private RetencionOnvoBloqueo() {}

    public static void tomar(PedidoRetencionOnvoRepository repo, EntityManager em, Long pedidoId) {
        if (repo == null || pedidoId == null) return;
        repo.findByPedidoIdForUpdate(pedidoId).ifPresent(r -> {
            if (em != null && em.contains(r)) em.refresh(r);
        });
    }
}
