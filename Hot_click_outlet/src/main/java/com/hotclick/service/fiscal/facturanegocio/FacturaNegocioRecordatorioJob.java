package com.hotclick.service.fiscal.facturanegocio;

import com.hotclick.utils.Constants;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Todos los días a las 9:00 (hora de Costa Rica), en horario de oficina y no de madrugada: recordatorios de la factura
 * a HotClick que pasó el plazo y, cerca del cierre del trimestre, el resumen para el ADMIN. Los dos pasos son
 * idempotentes: correr dos veces el mismo día no repite nada.
 */
@Component
public class FacturaNegocioRecordatorioJob {

    private static final Logger log = LoggerFactory.getLogger(FacturaNegocioRecordatorioJob.class);

    private final FacturaNegocioRecordatorioService recordatorios;
    private final Clock clock;

    /** Apagado por defecto: el envío programado se enciende con facturas.recordatorios.enabled=true. */
    @org.springframework.beans.factory.annotation.Value("${facturas.recordatorios.enabled:false}")
    private boolean habilitado;

    @org.springframework.beans.factory.annotation.Autowired
    public FacturaNegocioRecordatorioJob(FacturaNegocioRecordatorioService recordatorios) {
        this(recordatorios, Clock.system(Constants.ZONA_CR));
    }

    FacturaNegocioRecordatorioJob(FacturaNegocioRecordatorioService recordatorios, Clock clock) {
        this.recordatorios = recordatorios;
        this.clock = clock;
    }

    /** ShedLock solo envuelve métodos void. */
    @Scheduled(cron = "0 0 9 * * *", zone = "America/Costa_Rica")
    @SchedulerLock(name = "factura-negocio-recordatorios", lockAtMostFor = "PT30M", lockAtLeastFor = "PT5M")
    public void ejecutarProgramado() {
        if (!habilitado) {
            return;
        }
        ejecutar();
    }

    public void ejecutar() {
        LocalDateTime ahora = LocalDateTime.now(clock);
        try {
            recordatorios.recordarVencidas(ahora);
        } catch (RuntimeException e) {
            log.warn("[factura-negocio] fallaron los recordatorios: {}", e.getClass().getSimpleName());
        }
        try {
            recordatorios.avisarCierreTrimestral(ahora.toLocalDate());
        } catch (RuntimeException e) {
            log.warn("[factura-negocio] falló el resumen trimestral: {}", e.getClass().getSimpleName());
        }
    }
}
