package com.hotclick.service.pedido;

import com.hotclick.model.CobroQrParada;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import com.hotclick.repository.CobroQrParadaRepository;
import com.hotclick.repository.ComprobanteSinpeRepository;
import com.hotclick.repository.PagoRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.PaymentService;
import com.hotclick.service.payment.PedidoGrupoService;
import com.hotclick.utils.Constants;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** M-QR: con un cobro por QR abierto el ADMIN no puede confirmar el efectivo del pedido (sin doble cobro). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("M-QR: QR abierto bloquea confirmar efectivo")
class PedidoPagoManualCobroQrTest {

    @Mock private PedidoGrupoService pedidoGrupoService;
    @Mock private PagoRepository pagoRepository;
    @Mock private ComprobanteSinpeRepository comprobanteRepository;
    @Mock private PaymentService paymentService;
    @Mock private AuditoriaAdminRegistroService auditoria;
    @Mock private CompanyScope companyScope;
    @Mock private AutocompraNegocioGuard autocompraGuard;
    @Mock private EntityManager entityManager;
    @Mock private CobroQrParadaRepository cobrosQr;
    @InjectMocks private PedidoPagoManualService service;

    private Pedido pedido;

    @BeforeEach
    void armar() {
        pedido = new Pedido();
        pedido.setId(40L);
        pedido.setOrigen("ONLINE");
        pedido.setMetodoPago("CONTRA_ENTREGA");
        pedido.setMetodoEnvio("ENVIO_NORMAL_GAM");
        pedido.setEstadoPedido(Constants.PEDIDO_ENTREGADO);
        pedido.setTotalPedido(15_000);
        pedido.setUsuarioFinal(new Usuario());
        when(companyScope.isAdminIT()).thenReturn(true);
        when(companyScope.isImpersonating()).thenReturn(false);
        when(pedidoGrupoService.delGrupo(pedido)).thenReturn(List.of(pedido));
        when(pedidoGrupoService.pagoDelGrupo(pedido)).thenReturn(Optional.empty());
    }

    @Test
    @DisplayName("confirmar efectivo con QR abierto: error y no registra pago ni acredita")
    void bloqueaConfirmarEfectivo() {
        when(cobrosQr.existsByPedidoIdAndEstado(40L, CobroQrParada.CREADO)).thenReturn(true);

        assertThatThrownBy(() -> service.confirmarEfectivoRecibido(pedido))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage(PedidoPagoManualService.MENSAJE_COBRO_QR_ABIERTO);
        verify(pagoRepository, never()).save(any());
        verify(paymentService, never()).acreditarContraEntregaConfirmada(any(), any());
    }

    @Test
    @DisplayName("sin QR abierto el efectivo se confirma como siempre")
    void sinQrConfirma() {
        when(cobrosQr.existsByPedidoIdAndEstado(40L, CobroQrParada.CREADO)).thenReturn(false);
        when(paymentService.revisarSobreventa(any())).thenReturn(false);

        service.confirmarEfectivoRecibido(pedido);

        verify(paymentService).acreditarContraEntregaConfirmada(any(), any());
    }
}
