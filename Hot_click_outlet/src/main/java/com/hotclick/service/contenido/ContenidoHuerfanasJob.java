package com.hotclick.service.contenido;

import com.hotclick.model.ContenidoSubida;
import com.hotclick.utils.Constants;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Borra los videos subidos hace más de 24 horas que ningún contenido usa (el vendedor subió el archivo y nunca lo
 * guardó en un contenido): del bucket y de la tabla de subidas. Corre en una sola instancia (ShedLock). Con el
 * interruptor del contenido apagado no hace nada.
 */
@Component
public class ContenidoHuerfanasJob {

    private static final Logger log = LoggerFactory.getLogger(ContenidoHuerfanasJob.class);

    private final ContenidoSubidaService subidas;
    private final AlmacenVideoContenido almacen;
    private final ContenidoFlag flag;

    public ContenidoHuerfanasJob(ContenidoSubidaService subidas, AlmacenVideoContenido almacen, ContenidoFlag flag) {
        this.subidas = subidas;
        this.almacen = almacen;
        this.flag = flag;
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT15M")
    @SchedulerLock(name = "contenido-huerfanas", lockAtMostFor = "PT30M", lockAtLeastFor = "PT5M")
    public void ejecutar() {
        if (flag.habilitado()) limpiar(LocalDateTime.now(Constants.ZONA_CR).minusHours(24));
    }

    /** @return cuántas subidas huérfanas se borraron */
    int limpiar(LocalDateTime limite) {
        List<ContenidoSubida> huerfanas = subidas.huerfanas(limite);
        int borradas = 0;
        for (ContenidoSubida h : huerfanas) {
            try {
                almacen.eliminar(h.getClave());
                subidas.eliminar(h.getClave());
                borradas++;
            } catch (RuntimeException e) {
                log.warn("[contenido] no se pudo limpiar una subida huérfana: {}", e.getClass().getSimpleName());
            }
        }
        if (borradas > 0) log.info("[contenido] subidas huérfanas borradas: {}", borradas);
        return borradas;
    }
}
