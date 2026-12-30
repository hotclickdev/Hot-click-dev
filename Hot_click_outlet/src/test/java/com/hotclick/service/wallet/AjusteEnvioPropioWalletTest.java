package com.hotclick.service.wallet;

import com.hotclick.model.WalletTransaccion;
import com.hotclick.repository.WalletRepository;
import com.hotclick.repository.WalletTransaccionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/** Ajuste por envío propio: monto, idempotencia y reversa en el reembolso. */
class AjusteEnvioPropioWalletTest {

    private WalletRepository walletRepo;
    private WalletTransaccionRepository txRepo;
    private WalletCreditService svc;

    @BeforeEach
    void setUp() {
        walletRepo = mock(WalletRepository.class);
        txRepo = mock(WalletTransaccionRepository.class);
        svc = new WalletCreditService(walletRepo, txRepo);
        when(txRepo.saveAndFlush(any(WalletTransaccion.class))).thenAnswer(i -> i.getArgument(0));
        when(txRepo.save(any(WalletTransaccion.class))).thenAnswer(i -> i.getArgument(0));
        when(walletRepo.findSaldoDisponible(16L)).thenReturn(Optional.of(0L));
        when(walletRepo.sumarAcreditado(anyLong(), anyLong())).thenReturn(1);
        when(walletRepo.restarDisponible(anyLong(), anyLong())).thenReturn(1);
    }

    @Test
    void acredita_unMovimientoPositivoConReferenciaAlPedido() {
        assertThat(svc.acreditarAjusteEnvioPropio(16L, 690, 300L)).isTrue();
        ArgumentCaptor<WalletTransaccion> cap = ArgumentCaptor.forClass(WalletTransaccion.class);
        verify(txRepo).saveAndFlush(cap.capture());
        assertThat(cap.getValue().getTipo()).isEqualTo(WalletTransaccion.AJUSTE_ENVIO_PROPIO);
        assertThat(cap.getValue().getMonto()).isEqualTo(690L);
        assertThat(cap.getValue().getReferenciaTipo()).isEqualTo("PEDIDO");
        assertThat(cap.getValue().getReferenciaId()).isEqualTo(300L);
        assertThat(cap.getValue().getDescripcion()).contains("Ajuste de comisión sobre el envío");
        verify(walletRepo).sumarAcreditado(16L, 690L);
    }

    @Test
    void idempotente_segundaVezNoInsertaNiSuma() {
        when(txRepo.existsByReferenciaTipoAndReferenciaIdAndTipo("PEDIDO", 300L, WalletTransaccion.AJUSTE_ENVIO_PROPIO)).thenReturn(true);
        assertThat(svc.acreditarAjusteEnvioPropio(16L, 690, 300L)).isFalse();
        verify(txRepo, never()).saveAndFlush(any());
        verify(walletRepo, never()).sumarAcreditado(anyLong(), anyLong());
    }

    @Test
    void montoCeroONegativo_noAcredita() {
        assertThat(svc.acreditarAjusteEnvioPropio(16L, 0, 300L)).isFalse();
        assertThat(svc.acreditarAjusteEnvioPropio(16L, -1, 300L)).isFalse();
        verify(txRepo, never()).saveAndFlush(any());
    }

    private WalletTransaccion ajuste(Long payoutId) {
        WalletTransaccion a = new WalletTransaccion();
        a.setEmpresaId(16L); a.setTipo(WalletTransaccion.AJUSTE_ENVIO_PROPIO); a.setMonto(690L);
        a.setPayoutLiquidacionId(payoutId);
        return a;
    }

    @Test
    void reembolso_revierteElAjusteSinLiquidar() {
        when(txRepo.findFirstByReferenciaTipoAndReferenciaIdAndTipo("PEDIDO", 300L, WalletTransaccion.AJUSTE_ENVIO_PROPIO))
            .thenReturn(Optional.of(ajuste(null)));
        assertThat(svc.registrarDevolucion(300L)).isTrue(); // el pedido retenido no tiene crédito de venta
        ArgumentCaptor<WalletTransaccion> cap = ArgumentCaptor.forClass(WalletTransaccion.class);
        verify(txRepo).saveAndFlush(cap.capture());
        assertThat(cap.getValue().getTipo()).isEqualTo(WalletTransaccion.REVERSA_ENVIO_PROPIO);
        assertThat(cap.getValue().getMonto()).isEqualTo(-690L);
        verify(walletRepo).restarDisponible(16L, 690L);
    }

    @Test
    void reembolso_ajusteYaLiquidado_tambienRestaOAdeuda() {
        when(txRepo.findFirstByReferenciaTipoAndReferenciaIdAndTipo("PEDIDO", 300L, WalletTransaccion.AJUSTE_ENVIO_PROPIO))
            .thenReturn(Optional.of(ajuste(55L)));
        when(walletRepo.restarDisponible(16L, 690L)).thenReturn(0);
        when(walletRepo.adeudarFaltante(16L, 690L)).thenReturn(1);
        assertThat(svc.revertirAjusteEnvioPropio(300L)).isTrue();
        verify(walletRepo).adeudarFaltante(16L, 690L);
    }

    @Test
    void reembolso_idempotente_noDuplicaLaReversa() {
        when(txRepo.findFirstByReferenciaTipoAndReferenciaIdAndTipo("PEDIDO", 300L, WalletTransaccion.AJUSTE_ENVIO_PROPIO))
            .thenReturn(Optional.of(ajuste(null)));
        when(txRepo.existsByReferenciaTipoAndReferenciaIdAndTipo("PEDIDO", 300L, WalletTransaccion.REVERSA_ENVIO_PROPIO)).thenReturn(true);
        assertThat(svc.revertirAjusteEnvioPropio(300L)).isFalse();
        verify(txRepo, never()).saveAndFlush(any());
    }

    @Test
    void reembolsoSinAjuste_noHaceNada() {
        assertThat(svc.registrarDevolucion(301L)).isFalse();
        verify(txRepo, never()).saveAndFlush(any());
    }
}
