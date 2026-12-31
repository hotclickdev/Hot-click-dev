package com.hotclick.service.wallet;

import com.hotclick.model.MetodoCobro;
import com.hotclick.model.PayoutRequest;
import com.hotclick.model.WalletTransaccion;
import com.hotclick.repository.MetodoCobroRepository;
import com.hotclick.repository.PayoutRequestRepository;
import com.hotclick.repository.WalletRepository;
import com.hotclick.repository.WalletTransaccionRepository;
import com.hotclick.service.ModeracionAvisoService;
import com.hotclick.service.consola.QuincenaCalculo;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Service
public class WalletPayoutAdminService {

    private static final Logger log = LoggerFactory.getLogger(WalletPayoutAdminService.class);

    private final WalletRepository walletRepo;
    private final WalletTransaccionRepository txRepo;
    private final PayoutRequestRepository payoutRepo;
    private final MetodoCobroRepository metodoRepo;
    private final ModeracionAvisoService moderacionAvisoService;

    public WalletPayoutAdminService(WalletRepository walletRepo,
                                    WalletTransaccionRepository txRepo,
                                    PayoutRequestRepository payoutRepo,
                                    MetodoCobroRepository metodoRepo,
                                    ModeracionAvisoService moderacionAvisoService) {
        this.walletRepo = walletRepo;
        this.txRepo     = txRepo;
        this.payoutRepo = payoutRepo;
        this.metodoRepo = metodoRepo;
        this.moderacionAvisoService = moderacionAvisoService;
    }

    @Transactional
    public PayoutRequest aprobarPayout(Long payoutId, String notasAdmin) {
        PayoutRequest pr = payoutRepo.findByIdForUpdate(payoutId)
            .orElseThrow(() -> new IllegalArgumentException("Payout no encontrado: " + payoutId));

        if (!PayoutRequest.PENDIENTE.equals(pr.getEstado()) &&
            !PayoutRequest.EN_PROCESO.equals(pr.getEstado())) {
            throw new IllegalStateException("El payout ya fue " + pr.getEstado());
        }
        exigirCuentaAprobada(pr);

        walletRepo.bloquearFila(pr.getEmpresaId());
        int filas = walletRepo.confirmarPayout(pr.getEmpresaId(), pr.getMonto());
        if (filas == 0) {
            throw new IllegalStateException(
                "Saldo retenido insuficiente para empresa=" + pr.getEmpresaId() +
                " — posible inconsistencia de datos. Revisar manualmente.");
        }

        long saldoActual = walletRepo.findSaldoDisponible(pr.getEmpresaId()).orElse(0L);
        WalletTransaccion txPago = new WalletTransaccion();
        txPago.setEmpresaId(pr.getEmpresaId());
        txPago.setTipo(WalletTransaccion.DEBITO_PAYOUT);
        txPago.setMonto(-pr.getMonto());
        txPago.setSaldoTrasMovimiento(saldoActual);
        txPago.setReferenciaTipo(WalletTransaccion.REF_PAYOUT);
        txPago.setReferenciaId(pr.getId());
        txPago.setDescripcion("Retiro pagado — payout #" + pr.getId());
        txPago = txRepo.save(txPago);

        pr.setEstado(PayoutRequest.PAGADO);
        pr.setFechaPago(LocalDateTime.now(Constants.ZONA_CR));
        pr.setNotasAdmin(notasAdmin);
        pr.setWalletTxPagoId(txPago.getId());
        pr = payoutRepo.save(pr);

        log.info("[wallet] Payout #{} APROBADO empresa={} monto=₡{}",
            payoutId, pr.getEmpresaId(), pr.getMonto());
        moderacionAvisoService.avisarAprobado(
            pr.getEmpresaId(), "Tu retiro", "Retiro #" + pr.getId() + " · ₡" + pr.getMonto());
        return pr;
    }

    /**
     * Se valida la cuenta a la que va ESTE retiro: su destino es una copia del día en que se pidió. Si desde
     * entonces la cuenta se dio de baja o cambió de número, no se paga: se rechaza y se vuelve a pedir.
     * Los retiros anteriores sin cuenta guardada siguen exigiendo alguna cuenta aprobada.
     */
    private void exigirCuentaAprobada(PayoutRequest pr) {
        var activos = metodoRepo.findActivosByEmpresaId(pr.getEmpresaId());
        // seg-altos-2 (d): sin cuenta registrada no se paga (antes pasaba de largo).
        if (activos.isEmpty()) throw new IllegalStateException("No hay cuenta de cobro aprobada.");
        Long cuentaId = pr.getMetodoCobroId();
        var cuenta = activos.stream()
            .filter(metodo -> !metodo.isEnRevision())
            .filter(metodo -> cuentaId == null || cuentaId.equals(metodo.getId()))
            .findFirst().orElse(null);
        if (cuenta == null) {
            throw new IllegalStateException("No hay cuenta de cobro aprobada.");
        }
        if (cuentaId != null && !mismoDestino(pr, cuenta)) {
            throw new IllegalStateException("La cuenta de cobro cambió desde que se pidió el retiro. "
                + "Rechazalo para que se pida de nuevo.");
        }
        if (QuincenaCalculo.registradaEnQuincena(cuenta.getFechaCreacion(), LocalDate.now(Constants.ZONA_CR))) {
            throw new IllegalStateException("La cuenta se registró en esta quincena. Entra en la siguiente.");
        }
    }

    private static boolean mismoDestino(PayoutRequest pr, MetodoCobro cuenta) {
        String destino = MetodoCobro.TIPO_SINPE.equals(cuenta.getTipo()) ? pr.getDestinoSinpe() : pr.getDestinoIban();
        return destino != null && destino.equals(cuenta.getDestino());
    }

    @Transactional
    public PayoutRequest rechazarPayout(Long payoutId, String notasAdmin) {
        PayoutRequest pr = payoutRepo.findByIdForUpdate(payoutId)
            .orElseThrow(() -> new IllegalArgumentException("Payout no encontrado: " + payoutId));

        if (!PayoutRequest.PENDIENTE.equals(pr.getEstado()) &&
            !PayoutRequest.EN_PROCESO.equals(pr.getEstado())) {
            throw new IllegalStateException("El payout ya fue " + pr.getEstado());
        }

        walletRepo.bloquearFila(pr.getEmpresaId());
        long saldoPrevio = walletRepo.findSaldoDisponible(pr.getEmpresaId()).orElse(0L);
        if (walletRepo.liberarRetencion(pr.getEmpresaId(), pr.getMonto()) != 1) {
            throw new IllegalStateException(
                "Saldo retenido insuficiente para empresa=" + pr.getEmpresaId() +
                " — posible inconsistencia de datos. Revisar manualmente.");
        }

        long saldoActual = walletRepo.findSaldoDisponible(pr.getEmpresaId()).orElse(0L);
        long deudaCobrada = pr.getMonto() - (saldoActual - saldoPrevio);
        WalletTransaccion txLib = new WalletTransaccion();
        txLib.setEmpresaId(pr.getEmpresaId());
        txLib.setTipo(WalletTransaccion.LIBERACION_PAYOUT);
        txLib.setMonto(pr.getMonto());
        txLib.setSaldoTrasMovimiento(saldoActual);
        txLib.setReferenciaTipo(WalletTransaccion.REF_PAYOUT);
        txLib.setReferenciaId(pr.getId());
        txLib.setDescripcion(descripcionLiberacion(pr.getId(), deudaCobrada));
        txRepo.save(txLib);
        txRepo.liberarLiquidacion(pr.getId());

        pr.setEstado(PayoutRequest.RECHAZADO);
        pr.setNotasAdmin(notasAdmin);
        pr = payoutRepo.save(pr);

        log.info("[wallet] Payout #{} RECHAZADO empresa={} — fondos liberados, ₡{} cubren deuda",
            payoutId, pr.getEmpresaId(), deudaCobrada);
        moderacionAvisoService.avisarRechazado(
            pr.getEmpresaId(), "Tu retiro", "Retiro #" + pr.getId(), notasAdmin);
        return pr;
    }

    /** El historial del negocio explica por qué lo liberado no sube entero al disponible. */
    private static String descripcionLiberacion(Long payoutId, long deudaCobrada) {
        String base = "Retiro rechazado — fondos liberados — payout #" + payoutId;
        if (deudaCobrada <= 0) return base;
        return base + " (₡" + String.format("%,d", deudaCobrada) + " cubre la deuda por devoluciones)";
    }
}
