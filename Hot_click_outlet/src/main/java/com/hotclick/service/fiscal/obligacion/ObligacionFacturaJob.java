package com.hotclick.service.fiscal.obligacion;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Corre todos los días a las 06:10 (hora de Costa Rica) el ciclo automático de la obligación de factura por pedido. */
@Component
public class ObligacionFacturaJob {

    private static final Logger log = LoggerFactory.getLogger(ObligacionFacturaJob.class);

    private final ObligacionFacturaCiclo ciclo;

    public ObligacionFacturaJob(ObligacionFacturaCiclo ciclo) { this.ciclo = ciclo; }

    @Scheduled(cron = "0 10 6 * * *", zone = "America/Costa_Rica")
    @SchedulerLock(name = "obligacion-factura-pedido", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void ejecutarProgramado() {
        try {
            ciclo.ejecutar();
        } catch (RuntimeException e) {
            log.error("[factura-pedido] el ciclo diario falló: {}", e.getClass().getSimpleName());
        }
    }
}
