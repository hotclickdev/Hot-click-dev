package com.hotclick.service.telegram;

import com.hotclick.model.TelegramVinculacion;
import com.hotclick.model.Usuario;
import com.hotclick.repository.PedidoRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.TelegramClienteBotService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TelegramDetalleInvitadoTest {

    @Test
    void elDetalleNoMuestraElTelefonoGuardadoEnLaCuentaDeInvitado() {
        Usuario invitado = new Usuario();
        invitado.setIdentificacion("GUEST-1");
        invitado.setNombre("Invitado");
        invitado.setTelefono("61111111");
        TelegramFlujoSupport support = mock(TelegramFlujoSupport.class);
        when(support.clientePerteneceAEmpresa(5L, 7L)).thenReturn(true);
        when(support.nombreCompleto(any())).thenReturn("Invitado");
        UsuarioRepository usuarios = mock(UsuarioRepository.class);
        when(usuarios.findById(5L)).thenReturn(Optional.of(invitado));
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForMap(anyString(), any(), any())).thenReturn(Map.of("pedidos", 0L, "total", 0L));
        TelegramClienteBotService bot = mock(TelegramClienteBotService.class);
        TelegramClienteDetalleBuilder builder = new TelegramClienteDetalleBuilder();
        ReflectionTestUtils.setField(builder, "support", support);
        ReflectionTestUtils.setField(builder, "bot", bot);
        ReflectionTestUtils.setField(builder, "usuarioRepository", usuarios);
        ReflectionTestUtils.setField(builder, "jdbc", jdbc);
        if (org.springframework.util.ReflectionUtils.findField(TelegramClienteDetalleBuilder.class, "pedidoRepository") != null) {
            ReflectionTestUtils.setField(builder, "pedidoRepository", mock(PedidoRepository.class,
                i -> i.getMethod().isDefault() ? i.callRealMethod()
                    : List.class.isAssignableFrom(i.getMethod().getReturnType()) ? List.of("70000000")
                    : Mockito.RETURNS_DEFAULTS.answer(i)));
        }
        TelegramVinculacion v = new TelegramVinculacion();

        builder.mostrarDetalle(v, 7L, 5L);

        ArgumentCaptor<String> mensaje = ArgumentCaptor.forClass(String.class);
        verify(bot).enviarMensaje(any(), mensaje.capture(), anyList());
        assertThat(mensaje.getValue()).contains("70000000").doesNotContain("61111111");
    }
}
