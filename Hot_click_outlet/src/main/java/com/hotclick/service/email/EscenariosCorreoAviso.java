package com.hotclick.service.email;

import com.hotclick.model.ComprobanteFiscal;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Punto de entrada de los correos de la fase (c). Copia los datos dentro de la transacción y deja el envío para DESPUÉS
 * del commit: si la transacción se revierte no sale ningún correo, y si el correo falla el cambio ya quedó guardado.
 * Con los interruptores apagados no hace nada, y todo error de preparación se captura: nunca rompe el flujo del llamador.
 */
@Component
public class EscenariosCorreoAviso {

    private static final Logger log = LoggerFactory.getLogger(EscenariosCorreoAviso.class);

    @Autowired private EscenariosCorreoEnvio envio;

    /**
     * La tienda o HotClick cancelaron el pedido. Llamar dentro de la transacción.
     *
     * @param conCobro true si el pedido ya estaba pagado al cancelarlo
     * @return true si este aviso se hizo cargo del correo al comprador (interruptor encendido): el llamador no debe
     *         mandar además el seguimiento genérico con la nota, para que no lleguen dos correos
     */
    public boolean pedidoCancelado(Pedido pedido, CancelacionCorreoDatos.Quien quien, String motivo, boolean conCobro) {
        if (pedido == null) return false;
        boolean comprador = envio.cancelacionCompradorHabilitado();
        boolean negocio = envio.cancelacionNegocioHabilitado();
        if (!comprador && !negocio) return false;
        try {
            CancelacionCorreoDatos datos = CancelacionCorreoDatos.de(pedido, quien, motivo, conCobro);
            if (comprador) despuesDelCommit(() -> envio.enviarCanceladoAlComprador(datos));
            if (negocio) despuesDelCommit(() -> envio.enviarCanceladoAlNegocio(datos));
            return comprador;
        } catch (RuntimeException e) {
            log.warn("[correo-escenario] no se pudo preparar el aviso de cancelación del pedido {}: {}",
                pedido.getNumeroPedido(), e.getClass().getSimpleName());
            return false;
        }
    }

    /** Hacienda aceptó el comprobante. Llamar dentro de la transacción que lo dejó ACEPTADO (o justo después). */
    public void facturaEmitida(ComprobanteFiscal comprobante) {
        if (comprobante == null || !envio.facturaCompradorHabilitado()) return;
        try {
            FacturaCorreoDatos datos = FacturaCorreoDatos.de(comprobante);
            if (datos != null) despuesDelCommit(() -> envio.enviarFacturaEmitida(datos));
        } catch (RuntimeException e) {
            log.warn("[correo-escenario] no se pudo preparar el aviso de factura del comprobante {}: {}",
                comprobante.getId(), e.getClass().getSimpleName());
        }
    }

    /** La prueba del negocio terminó sin pago y pasó al flujo de impago. {@code ultimoDia}: último día de la prueba. */
    public void pruebaTerminada(Empresa empresa, LocalDate ultimoDia, int diasGracia) {
        plan(empresa, PlanCorreoDatos.Tipo.PRUEBA_TERMINADA, ultimoDia, diasGracia);
    }

    /** La tienda se suspendió por impago el día {@code hoy}. */
    public void suspendidoPorImpago(Empresa empresa, LocalDate hoy) {
        plan(empresa, PlanCorreoDatos.Tipo.SUSPENDIDO_IMPAGO, hoy, 0);
    }

    private void plan(Empresa empresa, PlanCorreoDatos.Tipo tipo, LocalDate fecha, int diasGracia) {
        if (empresa == null || !envio.planNegocioHabilitado()) return;
        try {
            PlanCorreoDatos datos = PlanCorreoDatos.de(empresa, tipo, fecha, diasGracia);
            despuesDelCommit(() -> envio.enviarPlan(datos));
        } catch (RuntimeException e) {
            log.warn("[correo-escenario] no se pudo preparar el aviso de plan de la empresa {}: {}",
                empresa.getId(), e.getClass().getSimpleName());
        }
    }

    /**
     * Un administrador aprobó o rechazó la verificación fiscal del negocio. Llamar dentro de la transacción.
     *
     * @param pctAntes comisión efectiva antes de la decisión; {@code pctDespues} la de después
     */
    public void verificacionFiscal(Empresa empresa, boolean aprobada, BigDecimal pctAntes, BigDecimal pctDespues,
                                   String motivo, LocalDate hoy) {
        if (empresa == null || !envio.comisionNegocioHabilitado()) return;
        try {
            ComisionCorreoDatos datos = ComisionCorreoDatos.de(empresa, aprobada, pctAntes, pctDespues, motivo);
            if (datos.cambiaAlgo()) despuesDelCommit(() -> envio.enviarComision(datos, hoy));
        } catch (RuntimeException e) {
            log.warn("[correo-escenario] no se pudo preparar el aviso de comisión de la empresa {}: {}",
                empresa.getId(), e.getClass().getSimpleName());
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
                    log.warn("[correo-escenario] el aviso post-commit falló: {}", e.getClass().getSimpleName());
                }
            }
        });
    }
}
