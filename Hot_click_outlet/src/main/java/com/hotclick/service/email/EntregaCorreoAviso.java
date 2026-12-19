package com.hotclick.service.email;

import com.hotclick.model.Pedido;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Punto de entrada que usan el cambio de estado del pedido y la confirmación del comprador. Copia los datos dentro de
 * la transacción y deja el envío para DESPUÉS del commit: si la transacción se revierte no sale ningún correo, y si el
 * correo falla la entrega o la acreditación ya quedaron guardadas. Con los interruptores apagados no hace nada.
 */
@Component
public class EntregaCorreoAviso {

    private static final Logger log = LoggerFactory.getLogger(EntregaCorreoAviso.class);

    @Autowired private EntregaCorreoEnvio envio;

    /**
     * El negocio pasó el pedido a ENTREGADO o COMPLETADO. Llamar dentro de la transacción.
     *
     * @param notaTienda nota opcional del cambio de estado; va dentro de este correo
     * @return true si este aviso se hizo cargo del correo al comprador (interruptor encendido): el llamador no debe
     *         mandar además el seguimiento genérico con la nota, para que no lleguen dos correos
     */
    public boolean pedidoEntregado(Pedido pedido, String notaTienda) {
        if (pedido == null || !envio.compradorHabilitado()) return false;
        try {
            EntregaCorreoDatos datos = EntregaCorreoDatos.de(pedido, notaTienda);
            despuesDelCommit(() -> envio.enviarEntregado(datos));
            return true;
        } catch (RuntimeException e) {
            log.warn("[entrega-correo] no se pudo preparar el aviso del pedido {}: {}", pedido.getNumeroPedido(), e.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * El comprador confirmó el recibido y se acreditó {@code montoLiberado} al negocio en esta transacción. Sin monto
     * (ya acreditado antes, prueba, efectivo, retenido por ONVO) no hay correo: nunca se anuncia dinero que no entró.
     */
    public void dineroLiberado(Pedido pedido, long montoLiberado) {
        if (pedido == null || montoLiberado <= 0 || !envio.negocioHabilitado()) return;
        try {
            LiberacionCorreoDatos datos = LiberacionCorreoDatos.de(pedido, montoLiberado);
            despuesDelCommit(() -> envio.enviarDineroLiberado(datos));
        } catch (RuntimeException e) {
            log.warn("[entrega-correo] no se pudo preparar el aviso de dinero liberado del pedido {}: {}",
                pedido.getNumeroPedido(), e.getClass().getSimpleName());
        }
    }

    private static void despuesDelCommit(Runnable accion) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            accion.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    accion.run();
                } catch (RuntimeException e) {
                    log.warn("[entrega-correo] el aviso post-commit falló: {}", e.getClass().getSimpleName());
                }
            }
        });
    }
}
