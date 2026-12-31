package com.hotclick.service.reembolso;

import com.hotclick.model.MovimientoStock;
import com.hotclick.model.Pago;
import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Producto;
import com.hotclick.model.WalletTransaccion;
import com.hotclick.repository.PagoRepository;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.WalletRepository;
import com.hotclick.repository.WalletTransaccionRepository;
import com.hotclick.service.OnvoService;
import com.hotclick.service.pos.PosSinpeOnvoService;
import com.hotclick.service.reembolso.ReembolsoOnvoService.ReembolsoException;
import com.hotclick.service.reembolso.ReembolsoOnvoService.ResolucionManual;
import com.hotclick.service.reembolso.ReembolsoOnvoService.Resultado;
import com.hotclick.service.stock.StockMovimientoSupport;
import com.hotclick.service.wallet.WalletCreditService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("Reembolso SINPE por ONVO (manual): pendiente, resolución DEVUELTO con crédito y stock, sin doble resolución")
class ReembolsoSinpeManualTest {

    private static final String INTENT = "pi_test_sinpe_fake";

    private final PedidoRepository pedidoRepository = mock(PedidoRepository.class);
    private final PagoRepository pagoRepository = mock(PagoRepository.class);
    private final ProductoRepository productoRepository = mock(ProductoRepository.class);
    private final StockMovimientoSupport movimientos = mock(StockMovimientoSupport.class);
    private final OnvoService onvo = mock(OnvoService.class);
    private final PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    private final WalletRepository walletRepo = mock(WalletRepository.class);
    private final WalletTransaccionRepository txRepo = mock(WalletTransaccionRepository.class);
    private final List<MovimientoStock> guardados = new ArrayList<>();
    private final List<WalletTransaccion> devoluciones = new ArrayList<>();
    private ReembolsoOnvoService service;
    private Pedido pedido;
    private Pago pago;
    private Producto producto;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        producto = new Producto();
        producto.setId(5L);
        producto.setStockActual(1);
        producto.setStockReservado(0);
        PedidoItem item = new PedidoItem();
        item.setProducto(producto);
        item.setCantidad(2);
        pedido = new Pedido();
        pedido.setId(7L);
        pedido.setNumeroPedido("HC-7");
        pedido.setEstadoPedido(Constants.PEDIDO_PAGADO);
        pedido.setItems(new ArrayList<>(List.of(item)));
        pedido.setStockDescontadoEn(LocalDateTime.now());
        pago = new Pago();
        pago.setId(70L);
        pago.setPedido(pedido);
        pago.setProveedor(Constants.PROVEEDOR_SINPE);
        pago.setEstadoPago(Constants.PAGO_CAPTURADO);
        pago.setMonto(15000);
        pago.setMerchantToken(PosSinpeOnvoService.PREFIJO_ONVO_PI + INTENT);
        when(pedidoRepository.findById(7L)).thenReturn(Optional.of(pedido));
        when(pedidoRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(pedido));
        when(pagoRepository.findTopByPedidoId(7L)).thenReturn(Optional.of(pago));
        when(pagoRepository.findById(70L)).thenReturn(Optional.of(pago));
        com.hotclick.model.Empresa empresa = new com.hotclick.model.Empresa();
        empresa.setId(3L);
        pedido.setEmpresa(empresa);
        when(productoRepository.findAllByIdsAndEmpresaForUpdate(anyList(), eq(3L))).thenReturn(List.of(producto));
        when(movimientos.buildMovimiento(any(), anyString(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), any(), any()))
            .thenAnswer(inv -> {
                MovimientoStock m = new MovimientoStock();
                m.setTipoMovimiento(inv.getArgument(1));
                m.setCantidad(inv.getArgument(2));
                return m;
            });
        doAnswer(inv -> { guardados.addAll((List<MovimientoStock>) inv.getArgument(0)); return null; })
            .when(movimientos).guardarLote(anyList());

        // Crédito de la venta ya acreditado al negocio: la devolución lo revierte (WalletCreditService real).
        WalletTransaccion credito = new WalletTransaccion();
        credito.setEmpresaId(3L);
        credito.setTipo(WalletTransaccion.CREDITO_VENTA);
        credito.setMonto(14000L);
        when(txRepo.findFirstByReferenciaTipoAndReferenciaIdAndTipo(WalletTransaccion.REF_PEDIDO, 7L, WalletTransaccion.CREDITO_VENTA))
            .thenReturn(Optional.of(credito));
        when(txRepo.existsByReferenciaTipoAndReferenciaIdAndTipo(WalletTransaccion.REF_PEDIDO, 7L, WalletTransaccion.DEVOLUCION))
            .thenAnswer(inv -> !devoluciones.isEmpty());
        when(txRepo.saveAndFlush(any(WalletTransaccion.class))).thenAnswer(inv -> {
            devoluciones.add(inv.getArgument(0));
            return inv.getArgument(0);
        });
        when(walletRepo.restarDisponible(3L, 14000L)).thenReturn(1);
        when(walletRepo.findSaldoDisponible(3L)).thenReturn(Optional.of(0L));
        WalletCreditService wallet = new WalletCreditService(walletRepo, txRepo);

        ReembolsoStockService stock = new ReembolsoStockService(productoRepository, movimientos);
        service = new ReembolsoOnvoService(pedidoRepository, pagoRepository, onvo, stock, txManager);
        ReflectionTestUtils.setField(service, "walletCredit", wallet);
    }

    @Test
    @DisplayName("SINPE cobrado: pasa a REEMBOLSO_PENDIENTE (202) sin llamar a ONVO, y repetirlo no cambia nada")
    void quedaPendienteYEsIdempotente() {
        Resultado r = service.reembolsar(7L);
        assertThat(r.status()).isEqualTo(202);
        assertThat(r.codigo()).isEqualTo(ReembolsoOnvoService.CODIGO_SINPE_MANUAL);
        assertThat(r.mensaje()).isEqualTo(ReembolsoOnvoService.MSG_SINPE_MANUAL);
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_REEMBOLSO_PENDIENTE);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSO_PENDIENTE);
        assertThat(pago.getReembolsoEstadoPedidoPrevio()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(pago.getReembolsoEstadoPagoPrevio()).isEqualTo(Constants.PAGO_CAPTURADO);
        assertThat(service.reembolsar(7L).status()).isEqualTo(202);
        assertThat(pago.getReembolsoEstadoPedidoPrevio()).isEqualTo(Constants.PEDIDO_PAGADO);
        verifyNoInteractions(onvo);
        assertThat(producto.getStockActual()).isEqualTo(1);
    }

    @Test
    @DisplayName("Pendiente -> DEVUELTO: pago REEMBOLSADO, pedido CANCELADO, stock repuesto y crédito revertido")
    void resueltoDevueltoRevierteTodo() {
        service.reembolsar(7L);
        Resultado r = service.resolverManual(7L, ResolucionManual.DEVUELTO, true, "admin");
        assertThat(r.status()).isEqualTo(200);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSADO);
        assertThat(pago.getMontoReembolsado()).isEqualTo(15000);
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_CANCELADO);
        assertThat(pago.getReembolsoResolucion()).isEqualTo("DEVUELTO");
        assertThat(pago.getReembolsoResueltoPor()).isEqualTo("admin");
        assertThat(producto.getStockActual()).isEqualTo(3);
        assertThat(guardados).hasSize(1);
        assertThat(devoluciones).hasSize(1);
        assertThat(devoluciones.get(0).getMonto()).isEqualTo(-14000L);
        verify(walletRepo).restarDisponible(3L, 14000L);
    }

    @Test
    @DisplayName("No se puede resolver dos veces: el segundo DEVUELTO da 409 y no repone stock ni revierte otra vez")
    void noDobleResolucion() {
        service.reembolsar(7L);
        service.resolverManual(7L, ResolucionManual.DEVUELTO, true, "admin");
        assertThatThrownBy(() -> service.resolverManual(7L, ResolucionManual.DEVUELTO, true, "admin"))
            .isInstanceOfSatisfying(ReembolsoException.class, e -> {
                assertThat(e.getStatus()).isEqualTo(409);
                assertThat(e.getMessage()).isEqualTo(ReembolsoOnvoService.MSG_MANUAL_NO_PENDIENTE);
            });
        assertThat(producto.getStockActual()).isEqualTo(3);
        assertThat(devoluciones).hasSize(1);
        // y pedir el reembolso otra vez sobre un pago ya devuelto tampoco hace nada
        assertThatThrownBy(() -> service.reembolsar(7L))
            .isInstanceOfSatisfying(ReembolsoException.class, e -> assertThat(e.getStatus()).isEqualTo(409));
    }

    @Test
    @DisplayName("DEVUELTO sin confirmar da 400 y deja el pedido pendiente")
    void exigeConfirmacion() {
        service.reembolsar(7L);
        assertThatThrownBy(() -> service.resolverManual(7L, ResolucionManual.DEVUELTO, false, "admin"))
            .isInstanceOfSatisfying(ReembolsoException.class, e -> assertThat(e.getStatus()).isEqualTo(400));
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_REEMBOLSO_PENDIENTE);
    }

    @Test
    @DisplayName("NO_DEVUELTO restaura PAGADO/CAPTURADO tras pedirlo a ONVO")
    void noDevueltoRestaura() {
        service.reembolsar(7L);
        service.resolverManual(7L, ResolucionManual.NO_DEVUELTO, false, "admin");
        assertThat(pedido.getEstadoPedido()).isEqualTo(Constants.PEDIDO_PAGADO);
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_CAPTURADO);
        assertThat(devoluciones).isEmpty();
    }

    @Test
    @DisplayName("Un pedido ya ENVIADO no se puede pasar a pendiente")
    void enviadoNoSePuede() {
        pedido.setEstadoPedido(Constants.PEDIDO_ENVIADO);
        assertThatThrownBy(() -> service.reembolsar(7L))
            .isInstanceOfSatisfying(ReembolsoException.class, e -> assertThat(e.getStatus()).isEqualTo(409));
        assertThat(pago.getEstadoPago()).isEqualTo(Constants.PAGO_CAPTURADO);
    }
}
