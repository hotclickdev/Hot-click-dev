package com.hotclick.service.email;

import com.hotclick.dto.CarritoAbandonadoRequestDTO;
import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import com.hotclick.service.ResendEmailService;
import com.hotclick.service.WhatsAppService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Envío de emails transaccionales relacionados con pedidos.
 * Extraído bit-idéntico de NotificacionEmailService — no cambia comportamiento.
 */
@Component
public class NotificacionPedidoEmailSender {

    private static final Logger log = LoggerFactory.getLogger(NotificacionPedidoEmailSender.class);

    @Autowired private ResendEmailService resendEmailService;
    @Autowired private WhatsAppService whatsAppService;
    @Autowired private PedidoEmailBuilder pedidoEmailBuilder;

    public void enviarConfirmacionPedido(Pedido pedido, String adminItEmail, String adminItTelefono) {
        enviarConfirmacionAlCliente(pedido);
        // Vendedor y admin siempre; no dependen de que haya usuarioFinal
        enviarNuevoPedidoAEmprendedor(pedido);
        whatsAppService.enviarNuevoPedidoAEmprendedor(pedido);
        enviarNuevoPedidoAAdminIT(pedido, adminItEmail);
        whatsAppService.enviarNuevoPedidoAAdminIT(pedido, adminItTelefono);
    }

    /**
     * Pedido registrado sin cobro todavía (tienda propia, pago al recibir). Al comprador va el correo
     * «pedido recibido» sin «Total pagado» ni el WhatsApp de confirmación; vendedor y admin, igual que siempre.
     */
    public void enviarPedidoRecibido(Pedido pedido, String adminItEmail, String adminItTelefono) {
        enviarPedidoRecibidoAlCliente(pedido);
        enviarNuevoPedidoAEmprendedor(pedido);
        whatsAppService.enviarNuevoPedidoAEmprendedor(pedido);
        enviarNuevoPedidoAAdminIT(pedido, adminItEmail);
        whatsAppService.enviarNuevoPedidoAAdminIT(pedido, adminItTelefono);
    }

    private void enviarPedidoRecibidoAlCliente(Pedido pedido) {
        Usuario cliente = pedido.getUsuarioFinal();
        if (cliente == null || cliente.getCorreo() == null || cliente.getCorreo().isBlank()
                || cliente.getCorreo().endsWith(".internal")) {
            return;
        }
        try {
            resendEmailService.send(
                cliente.getCorreo(),
                pedidoEmailBuilder.asuntoConfirmacion(pedido),
                pedidoEmailBuilder.buildPedidoRecibido(pedido, cliente)
            );
            log.info("Email pedido recibido enviado para pedido {}", pedido.getNumeroPedido());
        } catch (Exception e) {
            log.error("No se pudo enviar email de pedido recibido para pedido {}: {}", pedido.getNumeroPedido(), e.getMessage());
        }
    }

    private void enviarConfirmacionAlCliente(Pedido pedido) {
        Usuario cliente = pedido.getUsuarioFinal();
        if (cliente == null) return;
        // POS sin cliente: «mostrador@hotclick.internal» no es una casilla real; enviarle rebota en SendGrid.
        if (cliente.getCorreo() != null && !cliente.getCorreo().isBlank() && !cliente.getCorreo().endsWith(".internal")) {
            try {
                resendEmailService.send(
                    cliente.getCorreo(),
                    pedidoEmailBuilder.asuntoConfirmacion(pedido),
                    pedidoEmailBuilder.buildConfirmacionPedido(pedido, cliente)
                );
                log.info("Email confirmación enviado para pedido {}", pedido.getNumeroPedido());
            } catch (Exception e) {
                log.error("No se pudo enviar email de confirmación para pedido {}: {}", pedido.getNumeroPedido(), e.getMessage());
            }
        }
        whatsAppService.enviarConfirmacionPedido(pedido);
    }

    public void enviarNotificacionGuia(Pedido pedido) {
        Usuario cliente = pedido.getUsuarioFinal();
        if (cliente == null) return;
        // Email
        if (cliente.getCorreo() != null) {
            try {
                resendEmailService.send(
                    cliente.getCorreo(),
                    pedidoEmailBuilder.asuntoGuia(pedido),
                    pedidoEmailBuilder.buildNotificacionGuia(pedido, cliente)
                );
                log.info("Email guía enviado para pedido {}", pedido.getNumeroPedido());
            } catch (Exception e) {
                log.error("No se pudo enviar email de guía para pedido {}: {}", pedido.getNumeroPedido(), e.getMessage());
            }
        }
        // WhatsApp
        whatsAppService.enviarGuiaAsignada(pedido);
    }

    public void enviarSeguimientoEstado(Pedido pedido, String nota) {
        try { enviarSeguimientoEstadoSync(pedido, nota); }
        catch (Exception e) { log.error("No se pudo enviar email de seguimiento para pedido {}: {}", pedido.getNumeroPedido(), e.getMessage()); }
    }

    /** Versión síncrona — lanza excepción si SendGrid falla (usar desde el endpoint /notificar). */
    public void enviarSeguimientoEstadoSync(Pedido pedido, String nota) {
        Usuario cliente = pedido.getUsuarioFinal();
        if (cliente == null || cliente.getCorreo() == null)
            throw new IllegalStateException("El pedido no tiene correo de cliente registrado");
        resendEmailService.send(
            cliente.getCorreo(),
            pedidoEmailBuilder.asuntoSeguimiento(pedido),
            pedidoEmailBuilder.buildSeguimientoEstado(pedido, cliente, nota)
        );
        log.info("Email seguimiento enviado para pedido {}", pedido.getNumeroPedido());
    }

    public void enviarRecuperacionCarrito(
            String email, String tokenRecuperacion,
            List<CarritoAbandonadoRequestDTO.CartItemDTO> items,
            String appUrl) {
        try {
            resendEmailService.send(
                email,
                pedidoEmailBuilder.asuntoRecuperacionCarrito(),
                pedidoEmailBuilder.buildRecuperacionCarrito(tokenRecuperacion, items, appUrl)
            );
            log.info("Email recuperación carrito enviado");
        } catch (Exception e) {
            log.error("No se pudo enviar email de recuperación de carrito: {}", e.getMessage());
        }
    }

    public void enviarPagoFallido(Pedido pedido, String motivo) {
        Usuario cliente = pedido.getUsuarioFinal();
        if (cliente == null || cliente.getCorreo() == null) return;
        try {
            resendEmailService.send(
                cliente.getCorreo(),
                pedidoEmailBuilder.asuntoPagoFallido(pedido),
                pedidoEmailBuilder.buildPagoFallido(pedido, cliente, motivo)
            );
            log.info("Email pago fallido enviado para pedido {}", pedido.getNumeroPedido());
        } catch (Exception e) {
            log.error("No se pudo enviar email de pago fallido para pedido {}: {}", pedido.getNumeroPedido(), e.getMessage());
        }
    }

    /** El comprador canceló su propio pedido (sin cobro). Mismas guardas que el resto de correos al comprador. */
    public void enviarCanceladoPorComprador(Pedido pedido) {
        Usuario cliente = pedido.getUsuarioFinal();
        if (cliente == null || cliente.getCorreo() == null || cliente.getCorreo().isBlank()
                || cliente.getCorreo().endsWith(".internal")) {
            return;
        }
        try {
            resendEmailService.send(
                cliente.getCorreo(),
                pedidoEmailBuilder.asuntoCanceladoPorComprador(pedido),
                pedidoEmailBuilder.buildCanceladoPorComprador(pedido, cliente)
            );
            log.info("Email pedido cancelado por el comprador enviado para pedido {}", pedido.getNumeroPedido());
        } catch (Exception e) {
            log.error("No se pudo enviar email de pedido cancelado para pedido {}: {}", pedido.getNumeroPedido(), e.getMessage());
        }
    }

    public void enviarNuevoPedidoAEmprendedor(Pedido pedido) {
        if (pedido.getEmpresa() == null) return;
        String correo = pedido.getEmpresa().getCorreoEmpresa();
        if (correo == null || correo.isBlank()) return;
        try {
            resendEmailService.send(
                correo,
                "Nueva venta — " + pedido.getNumeroPedido(),
                pedidoEmailBuilder.buildNuevoPedidoEmprendedor(pedido)
            );
            log.info("Email nueva venta enviado a emprendedor para pedido {}",
                pedido.getNumeroPedido());
        } catch (Exception e) {
            log.error("No se pudo enviar email nueva venta a emprendedor para pedido {}: {}",
                pedido.getNumeroPedido(), e.getMessage());
        }
    }

    public void enviarNuevoPedidoAAdminIT(Pedido pedido, String correoAdminIT) {
        if (correoAdminIT == null || correoAdminIT.isBlank()) return;
        try {
            resendEmailService.send(
                correoAdminIT,
                "[ADMIN] Nuevo pedido — " + pedido.getNumeroPedido(),
                pedidoEmailBuilder.buildNuevoPedidoAdminIT(pedido)
            );
            log.info("Email nueva venta enviado a admin IT para pedido {}", pedido.getNumeroPedido());
        } catch (Exception e) {
            log.error("No se pudo enviar email nueva venta a admin IT para pedido {}: {}",
                pedido.getNumeroPedido(), e.getMessage());
        }
    }
}
