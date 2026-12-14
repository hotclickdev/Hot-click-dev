package com.hotclick.service.wallet;

import com.hotclick.repository.MetodoCobroRepository;
import com.hotclick.repository.PayoutRequestRepository;
import com.hotclick.repository.WalletRepository;
import com.hotclick.repository.WalletTransaccionRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("S-029: el retiro manual no puede pasar de lo que el ledger todavía le debe al negocio")
class WalletPayoutTopeNetoTest {

    @Test
    @DisplayName("con deuda de devoluciones el neto es menor al saldo: el retiro se rechaza antes de retener")
    void rechazaSobreElNeto() {
        WalletRepository walletRepo = mock(WalletRepository.class);
        WalletTransaccionRepository txRepo = mock(WalletTransaccionRepository.class);
        PayoutRequestRepository payoutRepo = mock(PayoutRequestRepository.class);
        MetodoCobroRepository metodoRepo = mock(MetodoCobroRepository.class);
        WalletPayoutRequestService svc = Mockito.spy(new WalletPayoutRequestService(walletRepo, txRepo, payoutRepo, mock(com.hotclick.service.ModeracionAdminAvisoService.class), metodoRepo));
        Mockito.doReturn(null).when(svc).cuentaVerificada(16L);
        // saldo mostrado 35 960, pero ventas 35 960 menos devoluciones 73 800 = neto -37 840
        when(txRepo.netoSinLiquidar(org.mockito.ArgumentMatchers.eq(16L), anyList())).thenReturn(-37840L);

        assertThatThrownBy(() -> svc.solicitarPayout(16L, 35960, "SINPE", null, null, null, null, null))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("devoluciones pendientes");
        verify(walletRepo, never()).retenerParaPayout(anyLong(), anyLong());
    }
}
