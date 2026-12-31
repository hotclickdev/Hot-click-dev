package com.hotclick.service.wallet;

import com.hotclick.model.MetodoCobro;
import com.hotclick.model.PayoutRequest;
import com.hotclick.model.WalletTransaccion;
import com.hotclick.repository.MetodoCobroRepository;
import com.hotclick.repository.PayoutRequestRepository;
import com.hotclick.repository.WalletRepository;
import com.hotclick.repository.WalletTransaccionRepository;
import com.hotclick.service.ModeracionAvisoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Aprobar un retiro bloquea la fila de la billetera antes de moverla")
class WalletPayoutAprobarCandadoTest {

    @Test
    @DisplayName("bloquearFila, confirmarPayout y recién entonces la lectura del saldo")
    void bloqueaAntesDeConfirmar() {
        WalletRepository walletRepo = mock(WalletRepository.class);
        WalletTransaccionRepository txRepo = mock(WalletTransaccionRepository.class);
        PayoutRequestRepository payoutRepo = mock(PayoutRequestRepository.class);
        MetodoCobroRepository metodoRepo = mock(MetodoCobroRepository.class);
        WalletPayoutAdminService svc = new WalletPayoutAdminService(walletRepo, txRepo, payoutRepo,
            metodoRepo, mock(ModeracionAvisoService.class));

        PayoutRequest retiro = new PayoutRequest();
        retiro.setId(7L);
        retiro.setEmpresaId(16L);
        retiro.setMonto(1000L);
        retiro.setEstado(PayoutRequest.PENDIENTE);
        MetodoCobro cuenta = new MetodoCobro();
        cuenta.setFechaCreacion(LocalDateTime.of(2020, 1, 1, 0, 0));

        when(payoutRepo.findByIdForUpdate(7L)).thenReturn(Optional.of(retiro));
        when(payoutRepo.save(retiro)).thenReturn(retiro);
        when(metodoRepo.findActivosByEmpresaId(16L)).thenReturn(List.of(cuenta));
        when(walletRepo.confirmarPayout(16L, 1000L)).thenReturn(1);
        when(walletRepo.findSaldoDisponible(16L)).thenReturn(Optional.of(500L));
        when(txRepo.save(any(WalletTransaccion.class))).thenAnswer(inv -> inv.getArgument(0));

        svc.aprobarPayout(7L, "ok");

        org.junit.jupiter.api.Assertions.assertEquals(PayoutRequest.PAGADO, retiro.getEstado());
        org.mockito.Mockito.verify(txRepo).save(org.mockito.ArgumentMatchers.argThat(tx ->
            WalletTransaccion.DEBITO_PAYOUT.equals(tx.getTipo())
                && Long.valueOf(-1000L).equals(tx.getMonto())
                && Long.valueOf(500L).equals(tx.getSaldoTrasMovimiento())));

        InOrder orden = inOrder(walletRepo);
        orden.verify(walletRepo).bloquearFila(16L);
        orden.verify(walletRepo).confirmarPayout(16L, 1000L);
        orden.verify(walletRepo).findSaldoDisponible(16L);
    }
}
