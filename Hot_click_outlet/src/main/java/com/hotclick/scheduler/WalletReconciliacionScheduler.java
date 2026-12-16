package com.hotclick.scheduler;
import com.hotclick.utils.Constants;

import com.hotclick.model.WalletAcreditacionFallida;
import com.hotclick.repository.WalletAcreditacionFallidaRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.WalletDlqTxOps;
import com.hotclick.service.WalletService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reintenta acreditaciones que fallaron en el hilo @Async de AggregatorService.
 *
 * Diseño:
 *   - Corre cada 5 minutos con ShedLock (seguro en multi-pod).
 *   - Lee la DLQ filtrando items con fecha_proximo_intento <= NOW().
 *   - Antes de acreditar revisa (una sola consulta por corrida) que el pedido no esté CANCELADO: un pedido
 *     cancelado o reembolsado no genera crédito; el item se marca PROCESADO sin acreditar.
 *   - Por cada item, llama WalletService.acreditarVenta — idempotente por diseño.
 *   - Si tiene éxito → marcarProcesado (REQUIRES_NEW).
 *   - Si DataIntegrityViolationException → acreditación ya existía → marcarProcesado.
 *   - Si otro error → marcarFallo con backoff exponencial (2^n minutos, tope 2h).
 *   - Si intentos >= maxIntentos → AGOTADO + log.error CRÍTICO.
 *
 * Un item AGOTADO requiere intervención manual:
 *   1. Verificar si el saldo del emprendedor es correcto.
 *   2. Si no: INSERT manual en wallet_transaccion + UPDATE en wallet_tb.
 *   3. Marcar item como PROCESADO manualmente en la DLQ.
 */
@Component
public class WalletReconciliacionScheduler {

    private static final Logger log = LoggerFactory.getLogger(WalletReconciliacionScheduler.class);

    private final WalletAcreditacionFallidaRepository dlqRepo;
    private final WalletService                       walletService;
    private final WalletDlqTxOps                     dlqTxOps;
    private final PedidoRepository                   pedidoRepository;

    public WalletReconciliacionScheduler(WalletAcreditacionFallidaRepository dlqRepo,
                                          WalletService walletService,
                                          WalletDlqTxOps dlqTxOps,
                                          PedidoRepository pedidoRepository) {
        this.dlqRepo       = dlqRepo;
        this.walletService = walletService;
        this.dlqTxOps      = dlqTxOps;
        this.pedidoRepository = pedidoRepository;
    }

    @Scheduled(fixedRate = 5 * 60 * 1000) // cada 5 minutos
    @SchedulerLock(name = "wallet_reconciliacion_dlq",
                   lockAtMostFor = "PT4M",
                   lockAtLeastFor = "PT30S")
    public void reintentarAcreditacionesFallidas() {
        List<WalletAcreditacionFallida> pendientes =
            dlqRepo.findPendientesParaReintento(LocalDateTime.now(Constants.ZONA_CR));

        if (pendientes.isEmpty()) return;

        log.info("[wallet-dlq] Reconciliación: {} acreditaciones pendientes de reintento", pendientes.size());

        Set<Long> cancelados = pedidosCancelados(pendientes);

        for (WalletAcreditacionFallida item : pendientes) {
            if (cancelados.contains(item.getPedidoId())) {
                // Pedido cancelado o reembolsado (CANCELADO): acreditar la venta sería dinero que no existe.
                dlqTxOps.marcarProcesado(item.getId());
                log.warn("[wallet-dlq] Item DLQ #{} descartado sin acreditar: el pedido {} está CANCELADO",
                    item.getId(), item.getPedidoId());
                continue;
            }
            try {
                walletService.acreditarVenta(
                    item.getEmpresaId(),
                    item.getMontoNeto(),
                    item.getTotalBruto(),
                    item.getComSaas(),
                    item.getComGw(),
                    item.getPedidoId()
                );
                dlqTxOps.marcarProcesado(item.getId());
                log.info("[wallet-dlq] Acreditación recuperada: pedido={} empresa={} neto=₡{}",
                    item.getPedidoId(), item.getEmpresaId(), item.getMontoNeto());

            } catch (DataIntegrityViolationException dup) {
                // El unique constraint detectó que la acreditación ya existía —
                // un reintento anterior tuvo éxito pero no pudo marcar el item.
                dlqTxOps.marcarProcesado(item.getId());
                log.info("[wallet-dlq] Item DLQ #{} resuelto por constraint (ya acreditado) — pedido={}",
                    item.getId(), item.getPedidoId());

            } catch (Exception e) {
                dlqTxOps.marcarFallo(item.getId(), e.getMessage());
            }
        }
    }

    /** Ids de pedidos de la DLQ que están CANCELADOS (un reembolso confirmado también deja el pedido CANCELADO). */
    private Set<Long> pedidosCancelados(List<WalletAcreditacionFallida> items) {
        Set<Long> ids = new HashSet<>();
        items.forEach(i -> { if (i.getPedidoId() != null) ids.add(i.getPedidoId()); });
        Set<Long> cancelados = new HashSet<>();
        // tenant-global-ok: reconciliación de plataforma (scheduler sin tenant), consulta acotada a los ids de la DLQ
        pedidoRepository.findAllById(ids).forEach(p -> {
            if (Constants.PEDIDO_CANCELADO.equals(p.getEstadoPedido())) cancelados.add(p.getId());
        });
        return cancelados;
    }
}
