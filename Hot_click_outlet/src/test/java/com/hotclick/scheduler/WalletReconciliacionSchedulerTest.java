package com.hotclick.scheduler;

import com.hotclick.model.Pedido;
import com.hotclick.model.WalletAcreditacionFallida;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.WalletAcreditacionFallidaRepository;
import com.hotclick.service.WalletDlqTxOps;
import com.hotclick.service.WalletService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WalletReconciliacionSchedulerTest {

    private final WalletAcreditacionFallidaRepository dlqRepo = mock(WalletAcreditacionFallidaRepository.class);
    private final WalletService walletService = mock(WalletService.class);
    private final WalletDlqTxOps dlqTxOps = mock(WalletDlqTxOps.class);
    private final PedidoRepository pedidoRepository = mock(PedidoRepository.class);
    private final WalletReconciliacionScheduler scheduler =
        new WalletReconciliacionScheduler(dlqRepo, walletService, dlqTxOps, pedidoRepository);

    private static WalletAcreditacionFallida item(long id, long pedidoId) {
        WalletAcreditacionFallida i = new WalletAcreditacionFallida();
        i.setId(id);
        i.setEmpresaId(3L);
        i.setPedidoId(pedidoId);
        i.setMontoNeto(14000L);
        i.setTotalBruto(15000L);
        i.setComSaas(500L);
        i.setComGw(500L);
        return i;
    }

    private static Pedido pedido(long id, String estado) {
        Pedido p = new Pedido();
        p.setId(id);
        p.setEstadoPedido(estado);
        return p;
    }

    @Test
    void pedidoCanceladoNoAcreditaYSeMarcaProcesado() {
        when(dlqRepo.findPendientesParaReintento(any(LocalDateTime.class))).thenReturn(List.of(item(1L, 7L), item(2L, 8L)));
        when(pedidoRepository.findAllById(any())).thenReturn(
            List.of(pedido(7L, Constants.PEDIDO_CANCELADO), pedido(8L, Constants.PEDIDO_PAGADO)));

        scheduler.reintentarAcreditacionesFallidas();

        verify(walletService, never()).acreditarVenta(eq(3L), anyLong(), anyLong(), anyLong(), anyLong(), eq(7L));
        verify(walletService).acreditarVenta(3L, 14000L, 15000L, 500L, 500L, 8L);
        verify(dlqTxOps).marcarProcesado(1L);
        verify(dlqTxOps).marcarProcesado(2L);
    }
}
