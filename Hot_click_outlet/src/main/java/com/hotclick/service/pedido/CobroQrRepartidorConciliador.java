package com.hotclick.service.pedido;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * M-QR: red de seguridad si se pierde el webhook de ONVO. Cada pocos minutos relee los QR abiertos: confirma los
 * pagados y cierra en ONVO los vencidos sin pagar (así el repartidor puede volver a efectivo).
 */
@Component
public class CobroQrRepartidorConciliador {

    private static final Logger log = LoggerFactory.getLogger(CobroQrRepartidorConciliador.class);

    private final CobroQrRepartidorService cobros;

    public CobroQrRepartidorConciliador(CobroQrRepartidorService cobros) { this.cobros = cobros; }

    @Scheduled(fixedDelayString = "${cobro-qr.conciliacion.intervalo-ms:120000}",
               initialDelayString = "${cobro-qr.conciliacion.retraso-inicial-ms:90000}")
    @SchedulerLock(name = "cobro_qr_repartidor_conciliar", lockAtMostFor = "PT5M", lockAtLeastFor = "PT30S")
    public void conciliar() {
        for (Long id : cobros.idsAbiertosLote()) {
            try {
                cobros.conciliarUno(id);
            } catch (RuntimeException e) {
                log.warn("[cobro-qr] Conciliación falló id={}: {}", id, e.getClass().getSimpleName());
            }
        }
    }
}
