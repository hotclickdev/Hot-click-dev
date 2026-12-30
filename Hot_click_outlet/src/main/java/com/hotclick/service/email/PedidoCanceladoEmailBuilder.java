package com.hotclick.service.email;

import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Correo al comprador que cancela su propio pedido (antes recibía «No pudimos procesar el pago… Intentar de nuevo»,
 * que es un mensaje de fallo y no de cancelación voluntaria). Solo se manda cuando no hubo cobro.
 */
@Component
class PedidoCanceladoEmailBuilder {

    @Autowired private EmailLayoutHelper layout;

    /** Asunto: «Cancelaste tu pedido #1052». */
    String asunto(Pedido pedido) {
        return "Cancelaste tu pedido #" + pedido.getNumeroPedido();
    }

    String buildCanceladoPorComprador(Pedido pedido, Usuario cliente) {
        String numero = layout.esc(pedido.getNumeroPedido());
        String escrito = pedido.getClienteNombre(); // invitado: lo que escribió, no «Invitado» de la cuenta
        String completo = escrito != null && !escrito.isBlank() ? escrito : cliente == null ? null : cliente.getNombre();
        String nombre = layout.esc(EntregaCorreoDatos.primerNombre(completo));
        String saludo = nombre.isEmpty() ? "Hola. " : "Hola, " + nombre + ". ";
        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_INFO, "caja", "Cancelaste tu pedido",
                "Tu pedido #" + numero + " quedó cancelado.")
            + layout.abrirCuerpo()
            + layout.parrafo(saludo + "Cancelaste tu pedido #" + numero + ". No se te hizo ningún cobro.")
            + layout.parrafo("Tus productos siguen esperándote si cambiás de opinión.")
            + layout.cta(layout.urlSitio("/categorias"), "Volver a la tienda")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }
}
