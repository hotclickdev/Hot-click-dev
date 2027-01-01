package com.hotclick.service;

import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import com.hotclick.service.whatsapp.WhatsAppMessageSender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** En compras web sin sesión, el aviso solo va a la cuenta si su teléfono es el escrito en el pedido. */
@ExtendWith(MockitoExtension.class)
class WhatsAppAvisoPedidoWebTest {

    @Mock private WhatsAppMessageSender messageSender;
    @InjectMocks private WhatsAppService service;

    @Test
    void conOtroTelefonoOSinTelefonoNoSeAvisaALaCuenta() {
        Usuario cuenta = cuenta();

        service.enviarConfirmacionPedido(pedido(cuenta, "Nombre escrito", "7000-0000"));
        service.enviarGuiaAsignada(pedido(cuenta, "Nombre escrito", null));
        service.enviarSolicitudResena(pedido(cuenta, "Nombre escrito", "7000-0000"));

        verifyNoInteractions(messageSender);
    }

    @Test
    void conElMismoTelefonoOConSesionSeAvisa() {
        Usuario cuenta = cuenta();

        service.enviarConfirmacionPedido(pedido(cuenta, "Nombre escrito", "+506 6111-1111"));
        service.enviarConfirmacionPedido(pedido(cuenta, null, null));

        verify(messageSender, times(2)).enviar(eq(cuenta), any(), any(), any(), any());
    }

    private static Usuario cuenta() {
        Usuario u = new Usuario();
        u.setTelefono("61111111");
        return u;
    }

    private static Pedido pedido(Usuario u, String nombreEscrito, String telefonoEscrito) {
        Pedido p = new Pedido();
        p.setUsuarioFinal(u);
        p.setClienteNombre(nombreEscrito);
        p.setClienteTel(telefonoEscrito);
        p.setTotalPedido(1000);
        return p;
    }
}
