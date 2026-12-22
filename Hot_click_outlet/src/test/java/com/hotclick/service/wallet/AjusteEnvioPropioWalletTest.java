package com.hotclick.service.wallet;

import com.hotclick.model.WalletTransaccion;
import com.hotclick.repository.WalletRepository;
import com.hotclick.repository.WalletTransaccionRepository;
import com.hotclick.service.envio.EnvioPropio;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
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

    private static BigDecimal pct(String v) { return new BigDecimal(v); }

    @Test
    void montos_porcentajeDelEnvio() {
        assertThat(EnvioPropio.ajusteComisionEnvio(pct("23"), 3000)).isEqualTo(690L);
        assertThat(EnvioPropio.ajusteComisionEnvio(pct("10"), 3000)).isEqualTo(300L);
    }

    @Test
    void montos_redondeoMitadHaciaArriba() {
        assertThat(EnvioPropio.ajusteComisionEnvio(pct("7.5"), 3001)).isEqualTo(225L);  // 225,075
        assertThat(EnvioPropio.ajusteComisionEnvio(pct("12.5"), 1004)).isEqualTo(126L); // 125,5
        assertThat(EnvioPropio.ajusteComisionEnvio(pct("0.01"), 1000)).isZero();        // 0,1
    }

    @Test
    void montos_sinEnvioOSinPorcentaje_noHayAjuste() {
        assertThat(EnvioPropio.ajusteComisionEnvio(null, 3000)).isZero();
        assertThat(EnvioPropio.ajusteComisionEnvio(pct("0"), 3000)).isZero();
        assertThat(EnvioPropio.ajusteComisionEnvio(pct("23"), 0)).isZero();
        assertThat(EnvioPropio.ajusteComisionEnvio(pct("23"), -5)).isZero();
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
        assertThat(cap.getValue().getDescripcion()).contains("Ajuste por envío propio");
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
