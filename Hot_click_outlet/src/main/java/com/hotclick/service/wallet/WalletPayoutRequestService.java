package com.hotclick.service.wallet;

import com.hotclick.exception.RetiroEnCursoException;
import com.hotclick.model.MetodoCobro;
import java.util.Optional;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataIntegrityViolationException;
import com.hotclick.model.PayoutRequest;
import com.hotclick.model.WalletTransaccion;
import com.hotclick.repository.MetodoCobroRepository;
import com.hotclick.repository.PayoutRequestRepository;
import com.hotclick.repository.WalletRepository;
import com.hotclick.repository.WalletTransaccionRepository;
import com.hotclick.service.ModeracionAdminAvisoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class WalletPayoutRequestService {

    private static final Logger log = LoggerFactory.getLogger(WalletPayoutRequestService.class);

    private final WalletRepository walletRepo;
    private final WalletTransaccionRepository txRepo;
    private final PayoutRequestRepository payoutRepo;
    private final ModeracionAdminAvisoService moderacionAdminAvisoService;
    private final MetodoCobroRepository metodoRepo;

    public WalletPayoutRequestService(WalletRepository walletRepo,
                                      WalletTransaccionRepository txRepo,
                                      PayoutRequestRepository payoutRepo,
                                      ModeracionAdminAvisoService moderacionAdminAvisoService,
                                      MetodoCobroRepository metodoRepo) {
        this.metodoRepo = metodoRepo;
        this.walletRepo = walletRepo;
        this.txRepo     = txRepo;
        this.payoutRepo = payoutRepo;
        this.moderacionAdminAvisoService = moderacionAdminAvisoService;
    }

    /**
     * Retiro manual pedido por el negocio. Desde V169 el destino es SIEMPRE la cuenta verificada
     * del negocio (los destinos enviados por el cliente se ignoran). Solo bloquea otro retiro MANUAL
     * abierto: las liquidaciones automáticas (TARJETA / CONTRA_ENTREGA) son independientes.
     */
    @Transactional
    public PayoutRequest solicitarPayout(Long empresaId, long monto, String metodo,
                                         String destinoSinpe, String destinoIban,
                                         String nombreTitular, String bancoDestino,
                                         String notas) {
        if (monto <= 0) throw new IllegalArgumentException("El monto del payout debe ser mayor a 0");
        MetodoCobro cuenta = cuentaVerificada(empresaId);
        // Bloquear antes de leer el neto: un reembolso simultáneo no se cuela entre la lectura y la retención.
        walletRepo.bloquearFila(empresaId);
        // S-029: además del disponible, el retiro no pasa de lo que el ledger todavía le debe al negocio
        // (ventas menos devoluciones). Cubre también las devoluciones anteriores a la deuda visible (V302).
        long neto = txRepo.netoSinLiquidar(empresaId, List.of(
            WalletTransaccion.CREDITO_VENTA, WalletTransaccion.DEVOLUCION, WalletTransaccion.AJUSTE_MANUAL,
            WalletTransaccion.AJUSTE_ENVIO_PROPIO, WalletTransaccion.REVERSA_ENVIO_PROPIO));
        if (monto > neto) {
            throw new IllegalStateException("Saldo insuficiente para procesar el retiro de ₡" + String.format("%,d", monto)
                + ": tenés devoluciones pendientes que se descuentan de tus ventas.");
        }
        return retenerYCrear(empresaId, monto, PayoutRequest.LIQ_MANUAL, cuenta, notas);
    }

    /** True si el negocio tiene un retiro manual sin resolver (pendiente o en proceso). */
    public boolean hayRetiroManualAbierto(Long empresaId) {
        return payoutRepo.existsByEmpresaIdAndTipoLiquidacionAndEstadoIn(empresaId, PayoutRequest.LIQ_MANUAL,
            List.of(PayoutRequest.PENDIENTE, PayoutRequest.EN_PROCESO));
    }

    public MetodoCobro cuentaVerificada(Long empresaId) {
        return new CuentaCobroVerificada(metodoRepo).exigir(empresaId);
    }

    /** Regla única de cuenta apta para pagos: {@link CuentaCobroVerificada} (compartida con seg-altos-2). */
    public Optional<MetodoCobro> buscarCuentaVerificada(Long empresaId) {
        return new CuentaCobroVerificada(metodoRepo).buscar(empresaId);
    }

    /**
     * Retiene saldo y crea el payout hacia la cuenta verificada. Usado por retiros manuales y liquidaciones.
     *
     * <p>F3b-011, modelo de bloqueo: (1) {@code SELECT … FOR UPDATE} sobre la fila de la billetera de la
     * empresa, así dos solicitudes simultáneas se serializan y la segunda ve el payout del primero y recibe
     * {@link RetiroEnCursoException} (409); (2) el UPDATE condicional {@code saldo_disponible >= monto}
     * impide saldo negativo; (3) el índice único parcial {@code uq_payout_activo_por_empresa_tipo} queda de
     * red final y, si salta, también se traduce a 409 en vez de un 500.
     */
    @Transactional
    public PayoutRequest retenerYCrear(Long empresaId, long monto, String tipoLiquidacion,
                                       MetodoCobro cuenta, String notas) {
        if (walletRepo.bloquearFila(empresaId).isEmpty()) {
            throw saldoInsuficiente(monto);
        }
        if (payoutRepo.existsByEmpresaIdAndTipoLiquidacionAndEstadoIn(empresaId, tipoLiquidacion,
                List.of(PayoutRequest.PENDIENTE, PayoutRequest.EN_PROCESO))) {
            throw new RetiroEnCursoException();
        }

        int filasActualizadas = walletRepo.retenerParaPayout(empresaId, monto);
        if (filasActualizadas == 0) {
            throw saldoInsuficiente(monto);
        }

        long saldoActual = walletRepo.findSaldoDisponible(empresaId).orElse(0L);
        WalletTransaccion txRetencion = new WalletTransaccion();
        txRetencion.setEmpresaId(empresaId);
        txRetencion.setTipo(WalletTransaccion.RETENCION_PAYOUT);
        txRetencion.setMonto(-monto);
        txRetencion.setSaldoTrasMovimiento(saldoActual);
        txRetencion.setReferenciaTipo(WalletTransaccion.REF_PAYOUT);
        txRetencion.setDescripcion(switch (tipoLiquidacion) {
            case PayoutRequest.LIQ_CONTRA_ENTREGA -> "Liquidación contra entrega (día siguiente)";
            case PayoutRequest.LIQ_TARJETA -> "Liquidación periódica de pagos con tarjeta";
            default -> "Retiro solicitado — en revisión";
        });
        txRetencion = txRepo.save(txRetencion);

        PayoutRequest pr = new PayoutRequest();
        pr.setEmpresaId(empresaId);
        pr.setMonto(monto);
        pr.setTipoLiquidacion(tipoLiquidacion);
        pr.setMetodoCobroId(cuenta.getId());
        if (MetodoCobro.TIPO_SINPE.equals(cuenta.getTipo())) {
            pr.setMetodo(PayoutRequest.METODO_SINPE);
            pr.setDestinoSinpe(cuenta.getDestino());
        } else {
            pr.setMetodo(PayoutRequest.METODO_TRANSFERENCIA);
            pr.setDestinoIban(cuenta.getDestino());
        }
        pr.setNotasSolicitante(notas);
        pr.setWalletTxRetencionId(txRetencion.getId());
        pr = guardarPayoutUnico(pr);

        txRetencion.setReferenciaId(pr.getId());
        txRetencion.setPayoutLiquidacionId(pr.getId());
        txRepo.save(txRetencion);

        log.info("[wallet] Payout #{} {} empresa={} monto=₡{} metodo={}",
            pr.getId(), tipoLiquidacion, empresaId, monto, pr.getMetodo());
        moderacionAdminAvisoService.avisarPayout(pr.getId(), empresaId, monto);
        return pr;
    }

    private static IllegalStateException saldoInsuficiente(long monto) {
        return new IllegalStateException("Saldo insuficiente para procesar el retiro de ₡" + String.format("%,d", monto));
    }

    /** Red final de F3b-011: si el índice único de payout activo salta, responde 409 y no un 500. */
    private PayoutRequest guardarPayoutUnico(PayoutRequest pr) {
        try {
            return payoutRepo.saveAndFlush(pr);
        } catch (DataIntegrityViolationException e) {
            String detalle = String.valueOf(NestedExceptionUtils.getMostSpecificCause(e).getMessage());
            if (detalle.toLowerCase(java.util.Locale.ROOT).contains("uq_payout_activo")) {
                throw new RetiroEnCursoException();
            }
            throw e;
        }
    }
}
