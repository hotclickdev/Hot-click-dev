package com.hotclick.service;

import com.hotclick.exception.CancelacionSolicitadaRegistradaException;
import com.hotclick.model.Empresa;
import com.hotclick.model.Pedido;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.service.payment.PaymentUserCancellationService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Cancelación forzada: la solicitud se audita antes de tocar el pago")
class CancelacionForzadaAuditoriaTest {

    private final PedidoRepository pedidos = mock(PedidoRepository.class);
    private final AuditoriaAdminRegistroService auditoria = mock(AuditoriaAdminRegistroService.class);
    private final PaymentUserCancellationService pagos = mock(PaymentUserCancellationService.class);
    private final PedidoService service = new PedidoService();

    @BeforeEach
    void armar() {
        ReflectionTestUtils.setField(service, "pedidoRepository", pedidos);
        ReflectionTestUtils.setField(service, "auditoria", auditoria);
        ReflectionTestUtils.setField(service, "pagoCancelacion", pagos);
        Empresa empresa = new Empresa();
        empresa.setId(5L);
        Pedido pedido = new Pedido();
        pedido.setId(7L);
        pedido.setEmpresa(empresa);
        pedido.setEstadoPedido(Constants.PEDIDO_EN_PREPARACION);
        when(pedidos.findById(7L)).thenReturn(Optional.of(pedido));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            "admin", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Si ONVO no confirma el cierre, el motivo y el estado previo ya quedaron registrados")
    void onvoNoConfirma() {
        when(pagos.cerrarPagoOnvoAntesDeCancelarSinLocks(any()))
            .thenThrow(new CancelacionSolicitadaRegistradaException("sin confirmar"));

        assertThatThrownBy(() -> service.cancelarForzado(7L, "Error del negocio", null))
            .isInstanceOf(CancelacionSolicitadaRegistradaException.class);

        var orden = inOrder(auditoria, pagos);
        orden.verify(auditoria).registrarAparte(eq("PEDIDO_CANCELACION_FORZADA"), eq("PEDIDO"), eq(7L), eq(5L),
            contains("Estado previo: EN_PREPARACION. Motivo: Error del negocio"));
        orden.verify(pagos).cerrarPagoOnvoAntesDeCancelarSinLocks(any());
        verify(auditoria, never()).registrar(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Si no se puede auditar, no se toca el pago ni el pedido")
    void sinAuditoriaNoCancela() {
        doThrow(new IllegalStateException("bd")).when(auditoria).registrarAparte(any(), any(), any(), any(), any());

        assertThatThrownBy(() -> service.cancelarForzado(7L, "x", null)).isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(pagos);
        verify(pedidos, never()).findByIdForUpdate(any());
    }
}
