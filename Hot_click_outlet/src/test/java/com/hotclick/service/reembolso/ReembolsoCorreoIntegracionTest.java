package com.hotclick.service.reembolso;

import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.email.ReembolsoCorreoAviso;
import com.hotclick.service.email.ReembolsoCorreoDatos.Motivo;
import com.hotclick.service.pos.PosSinpeOnvoService;
import com.hotclick.service.reembolso.ReembolsoOnvoService.ResolucionManual;
import com.hotclick.service.stock.StockMovimientoSupport;
import com.hotclick.service.wallet.WalletCreditService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.ArrayList;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Reembolso: engancha los correos al comprador y al negocio sin cambiar el reembolso")
class ReembolsoCorreoIntegracionTest {

    private final PedidoRepository pedidoRepository = mock(PedidoRepository.class);
    private final PagoRepository pagoRepository = mock(PagoRepository.class);
    private final PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    private final WalletCreditService wallet = mock(WalletCreditService.class);
    private final ReembolsoCorreoAviso aviso = mock(ReembolsoCorreoAviso.class);
    private ReembolsoOnvoService service;
    private Pedido pedido;
    private Pago pago;

    @BeforeEach
    void setUp() {
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        pedido = new Pedido();
        pedido.setId(7L);
        pedido.setNumeroPedido("HC-7");
        pedido.setEstadoPedido(Constants.PEDIDO_PAGADO);
        pedido.setItems(new ArrayList<>());
        pago = new Pago();
        pago.setId(70L);
        pago.setPedido(pedido);
        pago.setProveedor(Constants.PROVEEDOR_SINPE);
        pago.setEstadoPago(Constants.PAGO_CAPTURADO);
        pago.setMonto(15000);
        pago.setMerchantToken(PosSinpeOnvoService.PREFIJO_ONVO_PI + "pi_test_correo_fake");
        when(pedidoRepository.findById(7L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(pedido));
        when(pagoRepository.findTopByPedidoId(7L)).thenReturn(Optional.of(pago));
        when(pagoRepository.findById(70L)).thenReturn(Optional.of(pago));
        ReembolsoStockService stock = new ReembolsoStockService(mock(ProductoRepository.class), mock(StockMovimientoSupport.class));
        service = new ReembolsoOnvoService(pedidoRepository, pagoRepository, mock(OnvoService.class), stock, txManager);
        ReflectionTestUtils.setField(service, "walletCredit", wallet);
        ReflectionTestUtils.setField(service, "correoAviso", aviso);
    }

    @Test
    @DisplayName("SINPE pasa a gestión manual: avisa al comprador una vez y el segundo clic no vuelve a avisar")
    void sinpeEnGestionAvisaUnaVez() {
        service.reembolsar(7L);
        verify(aviso).sinpeEnGestion(any(Pedido.class), any(Pago.class), eq(Motivo.OTRO));
        service.reembolsar(7L); // 202 repetido: ya estaba pendiente
        verify(aviso, org.mockito.Mockito.times(1)).sinpeEnGestion(any(), any(), any());
    }

    @Test
    @DisplayName("SINPE devuelto a mano: correo de reembolso completado, medio SINPE, y avisa si se revirtió la venta del negocio")
    void sinpeDevueltoAvisaCompletado() {
        when(wallet.registrarDevolucion(7L)).thenReturn(true);
        service.reembolsar(7L);
        service.resolverManual(7L, ResolucionManual.DEVUELTO, true, "admin");
        verify(aviso).reembolsoCompletado(any(Pedido.class), any(Pago.class), eq(true), eq(Motivo.OTRO), eq(true));
    }

    @Test
    @DisplayName("Sin crédito previo en el saldo del negocio, el aviso lo dice (ventaRevertida=false)")
    void sinCreditoPrevio() {
        when(wallet.registrarDevolucion(7L)).thenReturn(false);
        service.reembolsar(7L);
        service.resolverManual(7L, ResolucionManual.DEVUELTO, true, "admin");
        verify(aviso).reembolsoCompletado(any(Pedido.class), any(Pago.class), eq(true), eq(Motivo.OTRO), eq(false));
    }

    @Test
    @DisplayName("Pedido ya cancelado y cobrado: el motivo es CANCELACION")
    void cobroSobreCancelado() {
        pedido.setEstadoPedido(Constants.PEDIDO_CANCELADO);
        service.reembolsar(7L);
        verify(aviso).sinpeEnGestion(any(Pedido.class), any(Pago.class), eq(Motivo.CANCELACION));
    }

    @Test
    @DisplayName("Un reembolso que falla no avisa nada")
    void sinResolverNoAvisaCompletado() {
        service.reembolsar(7L);
        verify(aviso, never()).reembolsoCompletado(any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    @DisplayName("Sin el componente de correos cableado, el reembolso funciona igual")
    void sinAvisoCableado() {
        ReflectionTestUtils.setField(service, "correoAviso", null);
        service.reembolsar(7L);
        service.resolverManual(7L, ResolucionManual.DEVUELTO, true, "admin");
        org.assertj.core.api.Assertions.assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSADO);
    }
}
