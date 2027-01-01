package com.hotclick.controller;

import com.hotclick.controller.pedido.PedidoTenantResponder;
import com.hotclick.model.Pedido;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.NotificacionEmailService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PedidoNotificarTopeTest {

    @Mock private PedidoTenantResponder pedidoTenantResponder;
    @Mock private NotificacionEmailService notificacionEmailService;
    @Mock private RateLimiter rateLimiter;
    @InjectMocks private PedidoController controller;

    @Test
    void pasadoElTopeNoSeEnviaElAviso() {
        when(rateLimiter.tryAcquire("pedido-notificar:null", 3, 86400)).thenReturn(false);
        when(pedidoTenantResponder.conAcceso(anyLong(), anyString(), any())).thenAnswer(i -> {
            Function<Pedido, Object> accion = i.getArgument(2);
            accion.apply(new Pedido());
            return null;
        });

        assertThatThrownBy(() -> controller.notificarCliente(5L)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(notificacionEmailService);
    }
}
