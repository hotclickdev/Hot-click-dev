package com.hotclick.service.wallet;

import com.hotclick.model.WalletTransaccion;
import com.hotclick.repository.WalletRepository;
import com.hotclick.repository.WalletTransaccionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("S-027: el reembolso revierte el crédito del negocio en la billetera")
class WalletCreditDevolucionTest {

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
    }

    private WalletTransaccion credito(long monto, Long payoutId) {
        WalletTransaccion c = new WalletTransaccion();
        c.setEmpresaId(16L);
        c.setTipo(WalletTransaccion.CREDITO_VENTA);
        c.setMonto(monto);
        c.setPayoutLiquidacionId(payoutId);
        return c;
    }

    @Test
    @DisplayName("crédito sin liquidar: inserta DEVOLUCION negativa y baja el saldo disponible")
    void creditoSinLiquidar() {
        when(txRepo.findFirstByReferenciaTipoAndReferenciaIdAndTipo("PEDIDO", 288L, WalletTransaccion.CREDITO_VENTA))
            .thenReturn(Optional.of(credito(35960, null)));
        when(walletRepo.restarDisponible(16L, 35960L)).thenReturn(1);

        assertThat(svc.registrarDevolucion(288L)).isTrue();

        ArgumentCaptor<WalletTransaccion> cap = ArgumentCaptor.forClass(WalletTransaccion.class);
        verify(txRepo).saveAndFlush(cap.capture());
        assertThat(cap.getValue().getTipo()).isEqualTo(WalletTransaccion.DEVOLUCION);
        assertThat(cap.getValue().getMonto()).isEqualTo(-35960L);
        assertThat(cap.getValue().getReferenciaId()).isEqualTo(288L);
        verify(walletRepo).restarDisponible(16L, 35960L);
    }

    @Test
    @DisplayName("931-2 crédito ya liquidado: también baja el disponible y lo que falta queda como deuda")
    void creditoLiquidado() {
        when(txRepo.findFirstByReferenciaTipoAndReferenciaIdAndTipo("PEDIDO", 7L, WalletTransaccion.CREDITO_VENTA))
            .thenReturn(Optional.of(credito(1000, 99L)));
        when(walletRepo.restarDisponible(16L, 1000L)).thenReturn(0);
        when(walletRepo.adeudarFaltante(16L, 1000L)).thenReturn(1);

        assertThat(svc.registrarDevolucion(7L)).isTrue();

        verify(txRepo).saveAndFlush(any(WalletTransaccion.class));
        verify(walletRepo).adeudarFaltante(16L, 1000L);
    }

    @Test
    @DisplayName("931-7: si la deuda no se guarda, falla en vez de anotar una deuda que no existe")
    void deudaNoGuardada_falla() {
        when(txRepo.findFirstByReferenciaTipoAndReferenciaIdAndTipo("PEDIDO", 9L, WalletTransaccion.CREDITO_VENTA))
            .thenReturn(Optional.of(credito(500, null)));
        when(walletRepo.restarDisponible(16L, 500L)).thenReturn(0);
        when(walletRepo.adeudarFaltante(16L, 500L)).thenReturn(0);

        assertThatThrownBy(() -> svc.registrarDevolucion(9L)).isInstanceOf(IllegalStateException.class);

        verify(txRepo, never()).save(any(WalletTransaccion.class));
    }

    @Test
    @DisplayName("idempotente: si ya hay DEVOLUCION de ese pedido no hace nada")
    void idempotente() {
        when(txRepo.findFirstByReferenciaTipoAndReferenciaIdAndTipo("PEDIDO", 288L, WalletTransaccion.CREDITO_VENTA))
            .thenReturn(Optional.of(credito(35960, null)));
        when(txRepo.existsByReferenciaTipoAndReferenciaIdAndTipo("PEDIDO", 288L, WalletTransaccion.DEVOLUCION)).thenReturn(true);

        assertThat(svc.registrarDevolucion(288L)).isFalse();

        verify(txRepo, never()).saveAndFlush(any());
        verify(walletRepo, never()).restarDisponible(anyLong(), anyLong());
    }

    @Test
    @DisplayName("venta sin crédito (contra entrega, efectivo o prueba): no hay nada que revertir")
    void sinCredito() {
        when(txRepo.findFirstByReferenciaTipoAndReferenciaIdAndTipo(anyString(), anyLong(), anyString()))
            .thenReturn(Optional.empty());

        assertThat(svc.registrarDevolucion(5L)).isFalse();

        verify(txRepo, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("F3b-001 saldo insuficiente: bloquea la billetera, deja la deuda visible y no rompe el reembolso")
    void saldoInsuficiente() {
        when(txRepo.findFirstByReferenciaTipoAndReferenciaIdAndTipo("PEDIDO", 9L, WalletTransaccion.CREDITO_VENTA))
            .thenReturn(Optional.of(credito(500, null)));
        when(walletRepo.restarDisponible(16L, 500L)).thenReturn(0);
        when(walletRepo.adeudarFaltante(16L, 500L)).thenReturn(1);

        assertThat(svc.registrarDevolucion(9L)).isTrue();

        verify(walletRepo).bloquearFila(16L);
        verify(walletRepo).adeudarFaltante(16L, 500L);
        ArgumentCaptor<WalletTransaccion> cap = ArgumentCaptor.forClass(WalletTransaccion.class);
        verify(txRepo).save(cap.capture());
        assertThat(cap.getValue().getDescripcion()).contains("₡500 queda como deuda");
    }
}
