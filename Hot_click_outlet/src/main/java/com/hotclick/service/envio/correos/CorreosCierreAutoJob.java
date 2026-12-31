package com.hotclick.service.envio.correos;

import com.hotclick.utils.Constants;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Cierre automático de pedidos por Correos de Costa Rica según el rastreo de la guía. Corre todos los días a las 07:15
 * (hora de Costa Rica) y solo con {@code hotclick.correos.cierre-auto.enabled=true} (apagado por defecto).
 *
 * <p>Revisa los pedidos en ENVIADO con guía de Correos despachados en los últimos
 * {@code hotclick.correos.cierre-auto.dias-maximos} días, consulta cada guía y marca ENTREGADO solo con evidencia de
 * entrega ({@link CorreosEvidenciaEntrega}). Un error en una guía no frena las demás. Correrlo dos veces no repite
 * nada: el segundo pase ya no encuentra esos pedidos en ENVIADO.
 *
 * <p>Hoy el cliente es {@link CorreosSeguimientoNoIntegrado}: aunque se encienda, no cierra ningún pedido.
 */
@Component
public class CorreosCierreAutoJob {

    private static final Logger log = LoggerFactory.getLogger(CorreosCierreAutoJob.class);

    private final CorreosCierreAutoService cierre;
    private final CorreosSeguimientoCliente correos;
    private final boolean habilitado;
    private final int diasMaximos;
    private final int maximoPorCorrida;
    private final Clock clock;

    @Autowired
    public CorreosCierreAutoJob(CorreosCierreAutoService cierre, CorreosSeguimientoCliente correos,
                                @Value("${hotclick.correos.cierre-auto.enabled:false}") boolean habilitado,
                                @Value("${hotclick.correos.cierre-auto.dias-maximos:45}") int diasMaximos,
                                @Value("${hotclick.correos.cierre-auto.maximo-por-corrida:300}") int maximoPorCorrida) {
        this(cierre, correos, habilitado, diasMaximos, maximoPorCorrida, Clock.system(Constants.ZONA_CR));
    }

    CorreosCierreAutoJob(CorreosCierreAutoService cierre, CorreosSeguimientoCliente correos, boolean habilitado,
                         int diasMaximos, int maximoPorCorrida, Clock clock) {
        this.cierre = cierre;
        this.correos = correos;
        this.habilitado = habilitado;
        this.diasMaximos = Math.max(1, diasMaximos);
        this.maximoPorCorrida = Math.max(1, maximoPorCorrida);
        this.clock = clock;
    }

    /** ShedLock solo envuelve métodos void. */
    @Scheduled(cron = "0 15 7 * * *", zone = "America/Costa_Rica")
    @SchedulerLock(name = "correos-cierre-auto-rastreo", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void ejecutarProgramado() {
        ejecutar();
    }

    /** @return cuántos pedidos cerró en esta corrida (0 si está apagado). */
    public int ejecutar() {
        if (!habilitado) return 0;
        LocalDateTime ahora = LocalDateTime.now(clock);
        List<CandidatoCierreCorreos> candidatos = cierre.candidatos(ahora.minusDays(diasMaximos), maximoPorCorrida);
        int cerrados = 0;
        for (CandidatoCierreCorreos candidato : candidatos) {
            if (procesar(candidato, ahora)) cerrados++;
        }
        log.info("[correos-cierre-auto] revisados={} cerrados={}", candidatos.size(), cerrados);
        return cerrados;
    }

    private boolean procesar(CandidatoCierreCorreos candidato, LocalDateTime ahora) {
        try {
            CorreosSeguimiento seguimiento = correos.consultar(candidato.numeroGuia());
            if (!CorreosEvidenciaEntrega.hayEvidencia(seguimiento, candidato.fechaEnvio(), ahora)) return false;
            return cierre.cerrar(candidato, seguimiento);
        } catch (RuntimeException e) {
            log.warn("[correos-cierre-auto] pedido {} no se cerró: {}", candidato.pedidoId(), e.getClass().getSimpleName());
            return false;
        }
    }
}
