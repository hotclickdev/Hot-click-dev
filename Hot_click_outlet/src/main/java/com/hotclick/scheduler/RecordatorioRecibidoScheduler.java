package com.hotclick.scheduler;

import com.hotclick.model.Pedido;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.email.EntregaCorreoDatos;
import com.hotclick.service.email.EntregaCorreoEnvio;
import com.hotclick.utils.Constants;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * G10: recuerda al comprador confirmar el recibido de un pedido de envío propio que el negocio marcó entregado.
 * Primer recordatorio a los 3 días de la entrega y segundo a los 7; nunca más de dos por pedido (log único en
 * {@code hot_click_notificacion_correo_log}). Ventanas acotadas (3 a 6 y 7 a 14 días) para que, al encender el
 * interruptor, no salga una tanda de correos sobre pedidos viejos.
 *
 * <p>Solo existe con {@code hotclick.correos.entrega-comprador.enabled=true} (apagado por defecto).
 */
@Component
@ConditionalOnProperty(name = "hotclick.correos.entrega-comprador.enabled", havingValue = "true", matchIfMissing = false)
public class RecordatorioRecibidoScheduler {

    private static final Logger log = LoggerFactory.getLogger(RecordatorioRecibidoScheduler.class);

    static final int PRIMERO_DESDE_DIAS = 3;
    static final int SEGUNDO_DESDE_DIAS = 7;
    static final int SEGUNDO_HASTA_DIAS = 14;

    private final PedidoRepository pedidoRepository;
    private final EntregaCorreoEnvio envio;

    public RecordatorioRecibidoScheduler(PedidoRepository pedidoRepository, EntregaCorreoEnvio envio) {
        this.pedidoRepository = pedidoRepository;
        this.envio = envio;
    }

    @Scheduled(cron = "${hotclick.correos.recordatorio-recibido.cron:0 0 10 * * *}", zone = "America/Costa_Rica")
    @SchedulerLock(name = "recordatorio_confirmar_recibido", lockAtMostFor = "PT30M", lockAtLeastFor = "PT5M")
    public void recordarPendientes() {
        int enviados = recordar(LocalDate.now(Constants.ZONA_CR));
        if (enviados > 0) log.info("[recordatorio-recibido] {} recordatorio(s) enviado(s)", enviados);
    }

    /** @return cuántos recordatorios salieron hoy. */
    int recordar(LocalDate hoy) {
        int enviados = tanda(hoy.minusDays(SEGUNDO_DESDE_DIAS - 1L), hoy.minusDays(PRIMERO_DESDE_DIAS), 1);
        enviados += tanda(hoy.minusDays(SEGUNDO_HASTA_DIAS), hoy.minusDays(SEGUNDO_DESDE_DIAS), 2);
        return enviados;
    }

    private int tanda(LocalDate desde, LocalDate hasta, int numero) {
        int enviados = 0;
        for (Pedido p : pedidoRepository.findEnvioPropioSinConfirmar(desde, hasta)) {
            try {
                if (envio.enviarRecordatorio(EntregaCorreoDatos.de(p, null), numero)) enviados++;
            } catch (RuntimeException e) {
                log.warn("[recordatorio-recibido] pedido {}: {}", p.getNumeroPedido(), e.getClass().getSimpleName());
            }
        }
        return enviados;
    }
}
