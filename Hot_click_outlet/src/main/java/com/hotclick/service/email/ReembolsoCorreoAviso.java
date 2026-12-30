package com.hotclick.service.email;

import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.service.email.ReembolsoCorreoDatos.Medio;
import com.hotclick.service.email.ReembolsoCorreoDatos.Motivo;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Punto de entrada que usa el servicio de reembolsos. Copia los datos dentro de la transacción (el reembolso todavía no
 * hizo commit) y deja el envío para DESPUÉS del commit: si la transacción se revierte no sale ningún correo, y si el
 * correo falla el reembolso ya quedó guardado. Con los interruptores apagados no hace nada.
 */
@Component
public class ReembolsoCorreoAviso {

    private static final Logger log = LoggerFactory.getLogger(ReembolsoCorreoAviso.class);

    @Autowired private ReembolsoCorreoEnvio envio;

    /** Motivo según el estado del pedido antes del reembolso (el previo guardado, o el que tenía al llegar). */
    public static Motivo motivoDe(String estadoPrevioPedido) {
        if (Constants.PEDIDO_REVISION_SOBREVENTA.equals(estadoPrevioPedido)) return Motivo.SOBREVENTA;
        if (Constants.PEDIDO_CANCELADO.equals(estadoPrevioPedido)) return Motivo.CANCELACION;
        return Motivo.OTRO;
    }

    /** Reembolso completado. Llamar dentro de la transacción, con el pago ya en REEMBOLSADO y su monto devuelto puesto. */
    public void reembolsoCompletado(Pedido pedido, Pago pago, boolean sinpe, Motivo motivo, boolean ventaRevertida) {
        reembolsoCompletado(pedido, pago, sinpe, motivo, ventaRevertida, null);
    }

    /** Igual, para el reembolso de un solo paquete: {@code montoDevuelto} es lo devuelto por ese pedido. */
    public void reembolsoCompletado(Pedido pedido, Pago pago, boolean sinpe, Motivo motivo, boolean ventaRevertida,
                                    Integer montoDevuelto) {
        if (pedido == null || pago == null || !envio.habilitado()) return;
        try {
            ReembolsoCorreoDatos datos = ReembolsoCorreoDatos.de(pedido, pago, sinpe ? Medio.SINPE : Medio.TARJETA, motivo, ventaRevertida, montoDevuelto);
            despuesDelCommit(() -> envio.enviarConfirmado(datos));
        } catch (RuntimeException e) {
            log.warn("[reembolso-correo] no se pudo preparar el aviso del pedido {}: {}", pedido.getNumeroPedido(), e.getClass().getSimpleName());
        }
    }

    /** SINPE pasó a gestión manual con ONVO. Llamar dentro de la transacción. */
    public void sinpeEnGestion(Pedido pedido, Pago pago, Motivo motivo) {
        sinpeEnGestion(pedido, pago, motivo, null);
    }

    /** Igual, para un solo paquete: {@code montoDevuelto} es lo que se devolverá por ese pedido. */
    public void sinpeEnGestion(Pedido pedido, Pago pago, Motivo motivo, Integer montoDevuelto) {
        if (pedido == null || pago == null || !envio.habilitado()) return;
        try {
            ReembolsoCorreoDatos datos = ReembolsoCorreoDatos.de(pedido, pago, Medio.SINPE, motivo, false, montoDevuelto);
            despuesDelCommit(() -> envio.enviarSinpeEnProceso(datos));
        } catch (RuntimeException e) {
            log.warn("[reembolso-correo] no se pudo preparar el aviso SINPE del pedido {}: {}", pedido.getNumeroPedido(), e.getClass().getSimpleName());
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
                    log.warn("[reembolso-correo] el aviso post-commit falló: {}", e.getClass().getSimpleName());
                }
            }
        });
    }
}
