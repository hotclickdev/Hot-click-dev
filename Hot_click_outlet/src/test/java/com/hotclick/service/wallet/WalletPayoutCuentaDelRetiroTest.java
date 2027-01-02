package com.hotclick.service.wallet;

import com.hotclick.model.MetodoCobro;
import com.hotclick.model.PayoutRequest;
import com.hotclick.model.WalletTransaccion;
import com.hotclick.repository.MetodoCobroRepository;
import com.hotclick.repository.PayoutRequestRepository;
import com.hotclick.repository.WalletRepository;
import com.hotclick.repository.WalletTransaccionRepository;
import com.hotclick.service.ModeracionAvisoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Aprobar un retiro exige que su cuenta siga igual")
class WalletPayoutCuentaDelRetiroTest {

    private final WalletRepository walletRepo = mock(WalletRepository.class);
    private final WalletTransaccionRepository txRepo = mock(WalletTransaccionRepository.class);
    private final PayoutRequestRepository payoutRepo = mock(PayoutRequestRepository.class);
    private final MetodoCobroRepository metodoRepo = mock(MetodoCobroRepository.class);
    private final WalletPayoutAdminService svc = new WalletPayoutAdminService(walletRepo, txRepo, payoutRepo,
        metodoRepo, mock(ModeracionAvisoService.class));

    private final PayoutRequest retiro = new PayoutRequest();

    @BeforeEach
    void preparar() {
        retiro.setId(7L);
        retiro.setEmpresaId(16L);
        retiro.setMonto(1000L);
        retiro.setEstado(PayoutRequest.PENDIENTE);
        retiro.setMetodoCobroId(3L);
        retiro.setDestinoSinpe("00000001");
        when(payoutRepo.findByIdForUpdate(7L)).thenReturn(Optional.of(retiro));
    }

    private static MetodoCobro cuenta(long id, String destino) {
        MetodoCobro m = new MetodoCobro();
        m.setId(id);
        m.setTipo(MetodoCobro.TIPO_SINPE);
        m.setDestino(destino);
        m.setFechaCreacion(LocalDateTime.of(2020, 1, 1, 0, 0));
        return m;
    }

    @Test
    @DisplayName("la cuenta cambió de número → no se paga")
    void destinoCambiado() {
        when(metodoRepo.findActivosByEmpresaId(16L)).thenReturn(List.of(cuenta(3L, "00000002")));

        assertThatThrownBy(() -> svc.aprobarPayout(7L, "ok")).isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("cambió");
        verifyNoInteractions(walletRepo, txRepo);
    }

    @Test
    @DisplayName("la cuenta del retiro ya no está; otra aprobada no la suple")
    void cuentaDadaDeBaja() {
        when(metodoRepo.findActivosByEmpresaId(16L)).thenReturn(List.of(cuenta(4L, "00000001")));

        assertThatThrownBy(() -> svc.aprobarPayout(7L, "ok")).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(walletRepo, txRepo);
    }

    @Test
    @DisplayName("misma cuenta y mismo número → se paga")
    void cuentaIgual() {
        when(metodoRepo.findActivosByEmpresaId(16L))
            .thenReturn(List.of(cuenta(4L, "00000009"), cuenta(3L, "00000001")));
        when(walletRepo.confirmarPayout(16L, 1000L)).thenReturn(1);
        when(txRepo.save(any(WalletTransaccion.class))).thenAnswer(inv -> inv.getArgument(0));
        when(payoutRepo.save(retiro)).thenReturn(retiro);

        assertThat(svc.aprobarPayout(7L, "ok").getEstado()).isEqualTo(PayoutRequest.PAGADO);
    }
}
