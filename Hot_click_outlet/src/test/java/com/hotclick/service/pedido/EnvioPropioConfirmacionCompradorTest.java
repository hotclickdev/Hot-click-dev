package com.hotclick.service.pedido;

import com.hotclick.model.Pedido;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.AggregatorService;
import com.hotclick.service.payment.PaymentNotificationsFacade;
import com.hotclick.service.payment.PedidoGrupoService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Envío propio: el dinero del negocio se libera cuando el comprador confirma que recibió, no al marcar «entregado». */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Envío propio — liberación del dinero por confirmación del comprador")
class EnvioPropioConfirmacionCompradorTest {

    private static final String TOKEN = "a".repeat(64);

    @Mock AggregatorService aggregatorService;
    @InjectMocks PaymentNotificationsFacade facade;

    @Mock PedidoRepository pedidoRepository;
    @Mock PedidoGrupoService pedidoGrupoService;
    @Mock com.hotclick.service.email.EntregaCorreoAviso entregaCorreoAviso;

    private static Pedido pedido(String metodoEnvio, String estado) {
        Pedido p = new Pedido();
        p.setId(7L);
        p.setMetodoEnvio(metodoEnvio);
        p.setEstadoPedido(estado);
        return p;
    }

    private SeguimientoPedidoPublicoService servicio() {
        return new SeguimientoPedidoPublicoService(pedidoRepository, pedidoGrupoService, facade);
    }

    @Test
    @DisplayName("el negocio marca entregado: con envío propio NO se acredita nada todavía")
    void entregadoNoAcreditaEnvioPropio() {
        facade.onPedidoEntregado(pedido(Constants.ENVIO_PROPIO_NEGOCIO, Constants.PEDIDO_ENTREGADO));
        verify(aggregatorService, never()).acreditarVentaEnTransaccion(any());
        verify(aggregatorService, never()).acreditarAjusteEnvioPropio(any());
    }

    @Test
    @DisplayName("el negocio marca entregado: un envío normal sigue acreditando como siempre")
    void entregadoEnvioNormalAcredita() {
        Pedido p = pedido(Constants.ENVIO_RETIRO, Constants.PEDIDO_ENTREGADO);
        facade.onPedidoEntregado(p);
        verify(aggregatorService).acreditarVentaEnTransaccion(p);
    }

    @Test
    @DisplayName("el comprador confirma: se acredita la venta y el ajuste del envío propio")
    void confirmacionAcredita() {
        Pedido p = pedido(Constants.ENVIO_PROPIO_NEGOCIO, Constants.PEDIDO_ENTREGADO);
        facade.onCompradorConfirmoRecibido(p);
        verify(aggregatorService).acreditarVentaEnTransaccion(p);
        verify(aggregatorService).acreditarAjusteEnvioPropio(p);
    }

    @Test
    @DisplayName("G11: si la confirmación acreditó la venta, avisa al negocio con el neto (venta + ajuste del envío)")
    void confirmacionAvisaDineroLiberado() {
        Pedido p = pedido(Constants.ENVIO_PROPIO_NEGOCIO, Constants.PEDIDO_ENTREGADO);
        when(aggregatorService.acreditarVentaEnTransaccion(p)).thenReturn(18_000L);
        when(aggregatorService.acreditarAjusteEnvioPropio(p)).thenReturn(350L);

        facade.onCompradorConfirmoRecibido(p);

        verify(entregaCorreoAviso).dineroLiberado(p, 18_350L);
    }

    @Test
    @DisplayName("G11: si la venta ya estaba acreditada (o no entra al wallet), no hay correo de dinero liberado")
    void sinAcreditacionNoAvisa() {
        Pedido p = pedido(Constants.ENVIO_PROPIO_NEGOCIO, Constants.PEDIDO_ENTREGADO);
        when(aggregatorService.acreditarVentaEnTransaccion(p)).thenReturn(0L);
        when(aggregatorService.acreditarAjusteEnvioPropio(p)).thenReturn(350L);

        facade.onCompradorConfirmoRecibido(p);

        verify(entregaCorreoAviso, never()).dineroLiberado(any(), org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    @DisplayName("confirmar un pedido que no es de envío propio no acredita nada")
    void confirmacionIgnoraOtrosEnvios() {
        facade.onCompradorConfirmoRecibido(pedido(Constants.ENVIO_RETIRO, Constants.PEDIDO_ENTREGADO));
        verify(aggregatorService, never()).acreditarVentaEnTransaccion(any());
    }

    @Test
    @DisplayName("solo se puede confirmar un envío propio ya entregado y sin confirmar")
    void puedeConfirmar() {
        assertThat(SeguimientoPedidoPublicoService.puedeConfirmar(pedido(Constants.ENVIO_PROPIO_NEGOCIO, Constants.PEDIDO_ENTREGADO))).isTrue();
        assertThat(SeguimientoPedidoPublicoService.puedeConfirmar(pedido(Constants.ENVIO_PROPIO_NEGOCIO, Constants.PEDIDO_ENVIADO))).isFalse();
        assertThat(SeguimientoPedidoPublicoService.puedeConfirmar(pedido(Constants.ENVIO_PROPIO_NEGOCIO, Constants.PEDIDO_CANCELADO))).isFalse();
        assertThat(SeguimientoPedidoPublicoService.puedeConfirmar(pedido(Constants.ENVIO_RETIRO, Constants.PEDIDO_ENTREGADO))).isFalse();
        Pedido yaConfirmado = pedido(Constants.ENVIO_PROPIO_NEGOCIO, Constants.PEDIDO_ENTREGADO);
        yaConfirmado.setRecibidoConfirmadoEn(java.time.LocalDateTime.now());
        assertThat(SeguimientoPedidoPublicoService.puedeConfirmar(yaConfirmado)).isFalse();
    }

    @Test
    @DisplayName("confirmarRecibido marca la fecha y libera una sola vez; repetir no hace nada")
    void confirmarRecibidoIdempotente() {
        Pedido p = pedido(Constants.ENVIO_PROPIO_NEGOCIO, Constants.PEDIDO_ENTREGADO);
        when(pedidoRepository.findByTokenSeguimiento(TOKEN)).thenReturn(Optional.of(p));
        when(pedidoGrupoService.delGrupo(p)).thenReturn(List.of(p));
        when(pedidoRepository.findByIdForUpdate(p.getId())).thenReturn(Optional.of(p)); // B1-2: bloqueo por id

        assertThat(servicio().confirmarRecibido(TOKEN)).contains(true);
        assertThat(p.getRecibidoConfirmadoEn()).isNotNull();
        verify(aggregatorService).acreditarVentaEnTransaccion(p);

        assertThat(servicio().confirmarRecibido(TOKEN)).contains(false); // ya confirmado
        verify(aggregatorService, org.mockito.Mockito.times(1)).acreditarVentaEnTransaccion(p);
    }

    @Test
    @DisplayName("confirmarRecibido con token inexistente o mal formado no revela nada")
    void tokenInvalido() {
        when(pedidoRepository.findByTokenSeguimiento(TOKEN)).thenReturn(Optional.empty());
        assertThat(servicio().confirmarRecibido(TOKEN)).isEmpty();
        assertThat(servicio().confirmarRecibido("corto")).isEmpty();
    }
}
