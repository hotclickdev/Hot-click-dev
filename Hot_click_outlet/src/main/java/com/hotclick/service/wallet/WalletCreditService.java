package com.hotclick.service.wallet;

import com.hotclick.model.WalletTransaccion;
import com.hotclick.repository.WalletRepository;
import com.hotclick.repository.WalletTransaccionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WalletCreditService {

    private static final Logger log = LoggerFactory.getLogger(WalletCreditService.class);

    private final WalletRepository walletRepo;
    private final WalletTransaccionRepository txRepo;

    public WalletCreditService(WalletRepository walletRepo, WalletTransaccionRepository txRepo) {
        this.walletRepo = walletRepo;
        this.txRepo     = txRepo;
    }

    @Transactional(readOnly = true)
    public boolean ventaYaAcreditada(Long pedidoId) {
        return pedidoId != null && txRepo.existsByReferenciaTipoAndReferenciaIdAndTipo(
            WalletTransaccion.REF_PEDIDO, pedidoId, WalletTransaccion.CREDITO_VENTA);
    }

    /**
     * S-027: un reembolso confirmado devuelve al comprador lo que se había acreditado al negocio, así que el
     * crédito de esa venta se revierte con un movimiento DEVOLUCION (negativo, idempotente por pedido).
     * <ul>
     *   <li>Venta sin crédito (contra entrega, efectivo, cobro de prueba): no hay nada que revertir.</li>
     *   <li>Crédito aún sin liquidar: baja el saldo disponible; si no alcanza (ya se retiró a mano), el
     *       faltante queda como deuda visible en la billetera (F3b-001, {@link #descontarOAdeudar}).</li>
     *   <li>Crédito ya liquidado (ya se pagó al negocio): queda la deuda en el ledger y la liquidación
     *       siguiente la descuenta del neto (los movimientos negativos se cubren primero).</li>
     * </ul>
     * Corre en la transacción del reembolso (REQUIRED).
     *
     * @return true si registró la devolución en esta llamada.
     */
    @Transactional
    public boolean registrarDevolucion(Long pedidoId) {
        if (pedidoId == null) return false;
        // Reembolso: también se revierte el ajuste por envío propio, si lo hubo (el pedido retenido no tiene crédito de venta).
        boolean reversa = revertirAjusteEnvioPropio(pedidoId);
        var credito = txRepo.findFirstByReferenciaTipoAndReferenciaIdAndTipo(
            WalletTransaccion.REF_PEDIDO, pedidoId, WalletTransaccion.CREDITO_VENTA).orElse(null);
        if (credito == null || credito.getMonto() == null || credito.getMonto() <= 0) return reversa;
        if (txRepo.existsByReferenciaTipoAndReferenciaIdAndTipo(
                WalletTransaccion.REF_PEDIDO, pedidoId, WalletTransaccion.DEVOLUCION)) return reversa;
        long monto = credito.getMonto();
        Long empresaId = credito.getEmpresaId();

        WalletTransaccion tx = new WalletTransaccion();
        tx.setEmpresaId(empresaId);
        tx.setTipo(WalletTransaccion.DEVOLUCION);
        tx.setMonto(-monto);
        tx.setSaldoTrasMovimiento(0L);
        tx.setReferenciaTipo(WalletTransaccion.REF_PEDIDO);
        tx.setReferenciaId(pedidoId);
        tx.setDescripcion("Devolución al comprador — pedido #" + pedidoId);
        tx = txRepo.saveAndFlush(tx);

        boolean sinLiquidar = credito.getPayoutLiquidacionId() == null;
        if (sinLiquidar) {
            anotarDeuda(tx, descontarOAdeudar(empresaId, monto, pedidoId));
        } else {
            log.info("[wallet] devolución pedido={} empresa={}: venta ya liquidada, se descuenta en la próxima liquidación", pedidoId, empresaId);
        }
        tx.setSaldoTrasMovimiento(walletRepo.findSaldoDisponible(empresaId).orElse(0L));
        txRepo.save(tx);
        log.info("[wallet] -₡{} devolución empresa={} pedido={}", monto, empresaId, pedidoId);
        return true;
    }

    /**
     * F3b-001 (regla conservadora, fail-closed): un movimiento negativo de un crédito que todavía no pasó por
     * una liquidación automática baja el saldo disponible. Si no alcanza (el negocio ya retiró ese dinero con
     * un retiro manual), se toma todo el disponible y el faltante queda como deuda visible
     * ({@code saldo_adeudado}) que se cobra primero de las próximas ventas. Nunca deja saldo negativo ni pierde
     * la diferencia. Bloquea la fila de la billetera para no cruzarse con un retiro simultáneo.
     *
     * @return lo que quedó como deuda (0 si alcanzó el disponible).
     */
    private long descontarOAdeudar(Long empresaId, long monto, Long pedidoId) {
        walletRepo.crearSiNoExiste(empresaId);
        walletRepo.bloquearFila(empresaId);
        if (walletRepo.restarDisponible(empresaId, monto) == 1) return 0L;
        long disponible = walletRepo.findSaldoDisponible(empresaId).orElse(0L);
        walletRepo.adeudarFaltante(empresaId, monto);
        long adeudado = monto - Math.max(disponible, 0L);
        log.warn("[ALERTA-PAGO] [wallet] pedido={} empresa={}: el disponible no alcanza para devolver ₡{}; ₡{} queda como deuda del negocio",
            pedidoId, empresaId, monto, adeudado);
        return adeudado;
    }

    /** Deja la deuda escrita en el movimiento, visible en el historial del negocio. */
    private static void anotarDeuda(WalletTransaccion tx, long adeudado) {
        if (adeudado <= 0) return;
        tx.setDescripcion(tx.getDescripcion() + " (saldo insuficiente: ₡" + String.format("%,d", adeudado)
            + " queda como deuda y se descuenta de las próximas ventas)");
    }

    /**
     * Ajuste por envío propio: acredita al negocio lo que ONVO le retuvo de comisión sobre el envío (lo asume la
     * plataforma). Idempotente por pedido (índice único referencia+tipo, V166) y revisado antes de insertar.
     *
     * @return true si acreditó en esta llamada.
     */
    @Transactional
    public boolean acreditarAjusteEnvioPropio(Long empresaId, long monto, Long pedidoId) {
        if (empresaId == null || pedidoId == null || monto <= 0) return false;
        if (txRepo.existsByReferenciaTipoAndReferenciaIdAndTipo(
                WalletTransaccion.REF_PEDIDO, pedidoId, WalletTransaccion.AJUSTE_ENVIO_PROPIO)) return false;
        WalletTransaccion tx = new WalletTransaccion();
        tx.setEmpresaId(empresaId);
        tx.setTipo(WalletTransaccion.AJUSTE_ENVIO_PROPIO);
        tx.setMonto(monto);
        tx.setSaldoTrasMovimiento(0L);
        tx.setReferenciaTipo(WalletTransaccion.REF_PEDIDO);
        tx.setReferenciaId(pedidoId);
        tx.setDescripcion("Ajuste por envío propio — pedido #" + pedidoId);
        tx = txRepo.saveAndFlush(tx);
        walletRepo.crearSiNoExiste(empresaId);
        if (walletRepo.sumarAcreditado(empresaId, monto) != 1) {
            throw new IllegalStateException("No se pudo acreditar el ajuste de envío propio de la empresa " + empresaId);
        }
        tx.setSaldoTrasMovimiento(walletRepo.findSaldoDisponible(empresaId).orElse(monto));
        txRepo.save(tx);
        log.info("[wallet] +₡{} ajuste envío propio empresa={} pedido={}", monto, empresaId, pedidoId);
        return true;
    }

    /**
     * Reembolso del pedido: revierte el ajuste por envío propio con un movimiento negativo (idempotente). Misma
     * lógica que {@link #registrarDevolucion}: si el ajuste ya se liquidó queda como deuda para la próxima liquidación.
     */
    @Transactional
    public boolean revertirAjusteEnvioPropio(Long pedidoId) {
        if (pedidoId == null) return false;
        var ajuste = txRepo.findFirstByReferenciaTipoAndReferenciaIdAndTipo(
            WalletTransaccion.REF_PEDIDO, pedidoId, WalletTransaccion.AJUSTE_ENVIO_PROPIO).orElse(null);
        if (ajuste == null || ajuste.getMonto() == null || ajuste.getMonto() <= 0) return false;
        if (txRepo.existsByReferenciaTipoAndReferenciaIdAndTipo(
                WalletTransaccion.REF_PEDIDO, pedidoId, WalletTransaccion.REVERSA_ENVIO_PROPIO)) return false;
        long monto = ajuste.getMonto();
        Long empresaId = ajuste.getEmpresaId();
        WalletTransaccion tx = new WalletTransaccion();
        tx.setEmpresaId(empresaId);
        tx.setTipo(WalletTransaccion.REVERSA_ENVIO_PROPIO);
        tx.setMonto(-monto);
        tx.setSaldoTrasMovimiento(0L);
        tx.setReferenciaTipo(WalletTransaccion.REF_PEDIDO);
        tx.setReferenciaId(pedidoId);
        tx.setDescripcion("Reversa del ajuste por envío propio (reembolso) — pedido #" + pedidoId);
        tx = txRepo.saveAndFlush(tx);
        if (ajuste.getPayoutLiquidacionId() == null) {
            anotarDeuda(tx, descontarOAdeudar(empresaId, monto, pedidoId));
        }
        tx.setSaldoTrasMovimiento(walletRepo.findSaldoDisponible(empresaId).orElse(0L));
        txRepo.save(tx);
        log.info("[wallet] -₡{} reversa ajuste envío propio empresa={} pedido={}", monto, empresaId, pedidoId);
        return true;
    }

    /**
     * Acredita el monto neto de una venta al wallet del emprendedor.
     *
     * ORDEN CRÍTICO para la consistencia:
     *   1. INSERT en ledger (con saveAndFlush para forzar evaluación del unique constraint)
     *   2. UPSERT atómico en wallet (solo si el INSERT tuvo éxito)
     *
     * @throws DataIntegrityViolationException si el pedido ya fue acreditado (idempotencia)
     */
    @Transactional
    public WalletTransaccion acreditarVenta(Long empresaId, long monto,
                                            long totalBruto, long comisionSaas, long comisionGw,
                                            Long pedidoId) {
        WalletTransaccion tx = new WalletTransaccion();
        tx.setEmpresaId(empresaId);
        tx.setTipo(WalletTransaccion.CREDITO_VENTA);
        tx.setMonto(monto);
        tx.setSaldoTrasMovimiento(0L);
        tx.setTotalBruto(totalBruto);
        tx.setComisionSaas(comisionSaas);
        tx.setComisionGw(comisionGw);
        tx.setReferenciaTipo(WalletTransaccion.REF_PEDIDO);
        tx.setReferenciaId(pedidoId);
        tx.setDescripcion("Venta procesada — pedido #" + pedidoId);
        tx = txRepo.saveAndFlush(tx);

        // QA-B02-5: crear la fila si falta (ON CONFLICT DO NOTHING, no aborta la transacción) y sumar
        // con un UPDATE simple. Corre dentro de la transacción de la confirmación del pago.
        walletRepo.crearSiNoExiste(empresaId);
        if (walletRepo.sumarAcreditado(empresaId, monto) != 1) {
            throw new IllegalStateException("No se pudo acreditar la billetera de la empresa " + empresaId);
        }

        long saldoActual = walletRepo.findSaldoDisponible(empresaId).orElse(monto);
        tx.setSaldoTrasMovimiento(saldoActual);
        WalletTransaccion saved = txRepo.save(tx);

        log.info("[wallet] +₡{} acreditados empresa={} pedido={} saldo={}",
            monto, empresaId, pedidoId, saldoActual);
        return saved;
    }
}
