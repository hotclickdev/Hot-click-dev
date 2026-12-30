package com.hotclick.service.email;

import com.hotclick.model.Pedido;
import com.hotclick.model.PedidoItem;
import com.hotclick.model.Usuario;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Correo de confirmación de pedido al cliente (Figma «Correo · Confirmación de pedido», 30:1599).
 */
@Component
class ConfirmacionPedidoEmailBuilder {

    @Autowired private EmailLayoutHelper layout;

    /** Asunto del correo: «Recibimos tu pedido #1048». */
    String asunto(Pedido pedido) {
        return "Recibimos tu pedido #" + pedido.getNumeroPedido();
    }

    String buildConfirmacionPedido(Pedido pedido, Usuario cliente) {
        return cuerpo(pedido, cliente, true);
    }

    /**
     * Pedido registrado que todavía no se cobró (efectivo o contra entrega en la tienda propia):
     * mismo correo, pero sin «Total pagado» ni «Gracias por tu compra».
     */
    String buildPedidoRecibido(Pedido pedido, Usuario cliente) {
        return cuerpo(pedido, cliente, false);
    }

    private String cuerpo(Pedido pedido, Usuario cliente, boolean pagado) {
        StringBuilder filas = new StringBuilder();
        for (PedidoItem item : pedido.getItems()) {
            String nombre = item.getProducto() != null ? layout.esc(item.getProducto().getNombreProducto()) : "Producto";
            String imgUrl = item.getProducto() != null ? item.getProducto().getImagenPrincipalUrl() : null;
            int cantidad = item.getCantidad() != null ? item.getCantidad() : 1;
            String detalle = layout.detalleUnidades(nombreTienda(pedido, item), cantidad);
            filas.append(layout.filaProducto(imgUrl, nombre, detalle, layout.monto(item.getSubtotalItem())));
        }

        boolean esEnvio = !MetodoEnvioTexto.esRetiro(pedido.getMetodoEnvio());
        String entrega = textoEntrega(pedido, esEnvio);

        StringBuilder montos = new StringBuilder();
        montos.append(layout.filaMonto("Productos", layout.monto(pedido.getSubtotal()), false));
        if (esEnvio) {
            boolean propioGratis = com.hotclick.service.envio.EnvioPropio.esEntregaPropia(pedido)
                && (pedido.getCostoEnvio() == null || pedido.getCostoEnvio() <= 0);

            boolean viajeEnOtro = com.hotclick.service.envio.EnvioPropio.viajeCobradoEnOtroPaquete(pedido);
            montos.append(layout.filaMonto(com.hotclick.service.envio.EnvioPropio.esEntregaPropia(pedido) ? "Envío del negocio" : "Envío",
                viajeEnOtro ? "Incluido en un solo viaje" : propioGratis ? "Gratis" : layout.monto(pedido.getCostoEnvio()), false));
        }
        montos.append(layout.filaMonto(pagado ? "Total pagado" : "Total a pagar al recibir",
            layout.monto(pedido.getTotalPedido()), true));

        String nombreCliente = primerNombre(pedido.nombreComprador());
        String saludo = pagado
            ? (nombreCliente.isEmpty() ? "¡Gracias por tu compra!" : "¡Gracias por tu compra, " + layout.esc(nombreCliente) + "!")
            : (nombreCliente.isEmpty() ? "Tu pedido quedó registrado" : "Tu pedido quedó registrado, " + layout.esc(nombreCliente));
        String bajada = pagado
            ? "Recibimos tu pedido #" + layout.esc(pedido.getNumeroPedido()) + ". Te avisamos por correo cuando salga."
            : "Recibimos tu pedido #" + layout.esc(pedido.getNumeroPedido()) + ". Lo pagás al recibirlo.";

        return layout.abrirHtml()
            + layout.headerConIcono(EmailLayoutHelper.FONDO_EXITO, "check", saludo, bajada)
            + layout.abrirCuerpo()
            + layout.caja(filas.toString())
            + layout.tablaMontos(montos.toString())
            + "<p style=\"margin:0 0 18px;color:#4D5560;font-size:14px;line-height:20px\">" + entrega + "</p>"
            + layout.cta(layout.urlSeguimiento(pedido), "Ver mi pedido")
            + layout.notaPequena("Garantía de 40 días activa: si tenés cualquier problema con tu pedido, escribinos por WhatsApp y lo resolvemos.")
            + layout.footer(EmailLayoutHelper.PREGUNTA_DUDAS);
    }

    /** «Envío normal GAM. Enviamos a …» con la dirección guardada en el pedido (V148). */
    private String textoEntrega(Pedido pedido, boolean esEnvio) {
        if (!esEnvio) {
            return "Retiro en tienda. Tu pedido va a estar listo para retirar en nuestra tienda.";
        }
        String etiqueta = "<strong style=\"color:#14171C\">" + MetodoEnvioTexto.etiqueta(pedido.getMetodoEnvio()) + "</strong>";
        String direccion = pedido.getDireccionEntrega();
        if (com.hotclick.service.envio.EnvioPropio.esEntregaPropia(pedido)) {
            return etiqueta + ". El negocio te entrega el pedido"
                + (direccion == null || direccion.isBlank() ? "" : " en " + layout.esc(direccion))
                + " y se comunica con vos para coordinar.";
        }
        if (direccion == null || direccion.isBlank()) {
            return etiqueta + ". Vas a recibir tu pedido en la dirección indicada.";
        }
        return etiqueta + ". Enviamos a " + layout.esc(direccion) + ".";
    }

    private String nombreTienda(Pedido pedido, PedidoItem item) {
        if (item.getProducto() != null && item.getProducto().getEmpresaNombre() != null
                && !item.getProducto().getEmpresaNombre().isBlank()) {
            return item.getProducto().getEmpresaNombre();
        }
        if (pedido.getEmpresa() != null && pedido.getEmpresa().getNombreComercial() != null) {
            return pedido.getEmpresa().getNombreComercial();
        }
        return "";
    }

    private String primerNombre(String nombre) {
        if (nombre == null || nombre.isBlank()) return "";
        return nombre.trim().split("\\s+")[0];
    }
}
