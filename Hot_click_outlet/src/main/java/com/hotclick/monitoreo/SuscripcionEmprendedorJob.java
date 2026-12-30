package com.hotclick.monitoreo;

import com.hotclick.service.suscripcion.SuscripcionEmprendedorService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Job diario (zona Costa Rica) de la mensualidad opcional Emprendedor: marca el inicio de cobro y, si está encendido
 * {@code exigir_pago}, exige el pago al terminar los días gratis. Con el interruptor apagado no hace nada.
 * ShedLock: una sola instancia a la vez; idempotente (las marcas se escriben una vez).
 */
@Component
public class SuscripcionEmprendedorJob {

    private final SuscripcionEmprendedorService servicio;

    public SuscripcionEmprendedorJob(SuscripcionEmprendedorService servicio) {
        this.servicio = servicio;
    }

    @Scheduled(cron = "0 20 3 * * *", zone = "America/Costa_Rica")
    @SchedulerLock(name = "suscripcion-emprendedor-mensual", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void ejecutar() {
        servicio.procesar();
    }
}
