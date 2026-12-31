package com.hotclick.service;



import com.hotclick.dto.CarritoAbandonadoRequestDTO;
import com.hotclick.dto.CupoEmprendedorEstado;

import com.hotclick.model.Pedido;

import com.hotclick.service.email.NotificacionNegocioEmailSender;

import com.hotclick.service.email.NotificacionPedidoEmailSender;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.beans.factory.annotation.Value;

import org.springframework.scheduling.annotation.Async;

import org.springframework.stereotype.Service;



/**

 * Fachada de emails transaccionales HotClick (Brand Book v1.1).

 * Delega construcción HTML a {@link com.hotclick.service.email} y envío a Resend/WhatsApp.

 */

@Service

public class NotificacionEmailService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(NotificacionEmailService.class);



    @Autowired private NotificacionPedidoEmailSender pedidoEmailSender;

    @Autowired private NotificacionNegocioEmailSender negocioEmailSender;



    @Value("${adminit.email:}")

    private String adminItEmail;



    @Value("${adminit.telefono:}")

    private String adminItTelefono;



    @Async("correoExecutor")

    public void enviarConfirmacionPedido(Pedido pedido) {
        if (esPedidoDePrueba(pedido)) return;

        pedidoEmailSender.enviarConfirmacionPedido(pedido, adminItEmail, adminItTelefono);

    }

    /** Pedido registrado que se paga al recibir: sin «Total pagado» (ver NotificacionPedidoEmailSender). */
    @Async("correoExecutor")
    public void enviarPedidoRecibido(Pedido pedido) {
        if (esPedidoDePrueba(pedido)) return;
        pedidoEmailSender.enviarPedidoRecibido(pedido, adminItEmail, adminItTelefono);
    }



    @Async("correoExecutor")

    public void enviarNotificacionGuia(Pedido pedido) {
        if (esPedidoDePrueba(pedido)) return;

        pedidoEmailSender.enviarNotificacionGuia(pedido);

    }



    @Async("correoExecutor")

    public void enviarSeguimientoEstado(Pedido pedido) {
        if (esPedidoDePrueba(pedido)) return;

        enviarSeguimientoEstado(pedido, null);

    }



    @Async("correoExecutor")

    public void enviarSeguimientoEstado(Pedido pedido, String nota) {
        if (esPedidoDePrueba(pedido)) return;

        pedidoEmailSender.enviarSeguimientoEstado(pedido, nota);

    }



    /** Versión síncrona — lanza excepción si SendGrid falla (usar desde el endpoint /notificar). */

    public void enviarSeguimientoEstadoSync(Pedido pedido, String nota) {
        if (esPedidoDePrueba(pedido)) return;

        pedidoEmailSender.enviarSeguimientoEstadoSync(pedido, nota);

    }



    @Async("correoExecutor")

    public void enviarRecuperacionCarrito(

            String email, String tokenRecuperacion,

            List<CarritoAbandonadoRequestDTO.CartItemDTO> items,

            String appUrl) {

        pedidoEmailSender.enviarRecuperacionCarrito(email, tokenRecuperacion, items, appUrl);

    }



    @Async("correoExecutor")

    public void enviarPagoFallido(Pedido pedido, String motivo) {
        if (esPedidoDePrueba(pedido)) return;

        pedidoEmailSender.enviarPagoFallido(pedido, motivo);

    }



    /** Cancelación voluntaria del comprador (sin cobro): reemplaza al correo «No pudimos procesar el pago». */
    @Async("correoExecutor")
    public void enviarPedidoCanceladoPorComprador(Pedido pedido) {
        if (esPedidoDePrueba(pedido)) return;
        pedidoEmailSender.enviarCanceladoPorComprador(pedido);
    }

    @Async("correoExecutor")

    public void enviarNuevoPedidoAEmprendedor(Pedido pedido) {
        if (esPedidoDePrueba(pedido)) return;

        pedidoEmailSender.enviarNuevoPedidoAEmprendedor(pedido);

    }



    @Async("correoExecutor")

    public void enviarNuevoPedidoAAdminIT(Pedido pedido, String correoAdminIT) {
        if (esPedidoDePrueba(pedido)) return;

        pedidoEmailSender.enviarNuevoPedidoAAdminIT(pedido, correoAdminIT);

    }



    @Async("correoExecutor")

    public void enviarBienvenidaEmprendedor(String correo, String nombre, String nombreEmpresa, boolean pendienteAprobacion) {

        negocioEmailSender.enviarBienvenidaEmprendedor(correo, nombre, nombreEmpresa, pendienteAprobacion);

    }



    @Async("correoExecutor")

    public void enviarAprobacionNegocio(String correo, String nombre, String nombreEmpresa) {

        negocioEmailSender.enviarAprobacionNegocio(correo, nombre, nombreEmpresa);

    }



    @Async("correoExecutor")

    public void enviarRechazoNegocio(String correo, String nombre, String nombreEmpresa) {
        enviarRechazoNegocio(correo, nombre, nombreEmpresa, null);
    }

    public void enviarRechazoNegocio(String correo, String nombre, String nombreEmpresa, String motivo) {
        negocioEmailSender.enviarRechazoNegocio(correo, nombre, nombreEmpresa, motivo);
    }



    /**

     * Enviada a quien invitan al equipo: enlace de un solo uso para ACEPTAR (no entra hasta aceptar).

     * Si passwordPlano != null es un usuario nuevo y se incluyen las credenciales.

     * Si passwordPlano == null es un usuario existente que se suma a otro negocio.

     */

    @Async("correoExecutor")

    public void enviarInvitacionMiembro(String correo, String nombre, String rolEnEmpresa,

                                        String nombreEmpresa, boolean cuentaNueva, String token) {

        negocioEmailSender.enviarInvitacionMiembro(correo, nombre, rolEnEmpresa, nombreEmpresa, cuentaNueva, token);

    }

    /** Aviso al dueño: soporte de HotClick invitó a alguien a su equipo. */
    @Async("correoExecutor")
    public void enviarAvisoSoporteInvitoMiembro(String correoDueno, String nombreDueno, String nombreEmpresa,
                                                String nombreInvitado, String correoEnmascarado) {
        negocioEmailSender.enviarAvisoSoporteInvitoMiembro(correoDueno, nombreDueno, nombreEmpresa,
            nombreInvitado, correoEnmascarado);
    }



    @Async("correoExecutor")

    public void enviarAltaEmprendedorAAdminIT(String nombreEmpresa, String correo,

                                              boolean cupoGratis, CupoEmprendedorEstado estado) {

        if (adminItEmail == null || adminItEmail.isBlank()) return;

        negocioEmailSender.enviarAltaEmprendedorAdmin(adminItEmail, nombreEmpresa, correo, cupoGratis, estado);

    }

    /** Alta pendiente de aprobación: el puesto de trial se asigna al aprobar, el aviso no habla de cupo consumido. */
    @Async("correoExecutor")
    public void enviarAltaEmprendedorPendienteAAdminIT(String nombreEmpresa, String correo, CupoEmprendedorEstado estado) {
        if (adminItEmail == null || adminItEmail.isBlank()) return;
        negocioEmailSender.enviarAltaEmprendedorPendienteAdmin(adminItEmail, nombreEmpresa, correo, estado);
    }

    /** MED-2: cobro sin stock, pago en reembolso pendiente y pedido en revisión. */
    @Async("correoExecutor")
    public void enviarAlertaSobreventaAAdminIT(Long pagoId, String numerosPedidos, Integer monto, String proveedor) {
        if (adminItEmail == null || adminItEmail.isBlank()) return;
        negocioEmailSender.enviarAlertaSobreventaAdmin(adminItEmail, pagoId, numerosPedidos, monto, proveedor);
    }

    /** Aviso sin PII al admin IT: cobro de ONVO sobre un grupo cancelado (pago en REEMBOLSO_PENDIENTE). */
    /** Lanza {@link com.hotclick.service.email.AdminItSinCorreoException} si no hay adminit.email (BAJO 3 #477). */
    public void enviarAvisoReembolsoPendienteAAdminIT(Long pagoId, String estado, String linkAdmin, com.hotclick.service.email.ReembolsoPendienteResumenItem.Origen origen,
                                                      com.hotclick.service.email.AvisoReembolsoDetalle detalle) {
        if (adminItEmail == null || adminItEmail.isBlank()) throw new com.hotclick.service.email.AdminItSinCorreoException();
        negocioEmailSender.enviarAvisoReembolsoPendienteAdmin(adminItEmail, pagoId, estado, linkAdmin, origen, detalle);
    }

    /** Correo resumen de REEMBOLSO_PENDIENTE viejos (punto 4 #477). Mismo contrato: lanza si no hay adminit.email. */
    public void enviarResumenReembolsosPendientesAAdminIT(
            java.util.List<com.hotclick.service.email.ReembolsoPendienteResumenItem> pagos, String linkAdmin) {
        if (adminItEmail == null || adminItEmail.isBlank()) throw new com.hotclick.service.email.AdminItSinCorreoException();
        negocioEmailSender.enviarResumenReembolsosPendientesAdmin(adminItEmail, pagos, linkAdmin);
    }


    /** BAJO: un pedido es_prueba no manda correos (ni WhatsApp asociado) a clientes, vendedores ni admin. */
    static boolean esPedidoDePrueba(Pedido pedido) {
        if (pedido != null && pedido.isEsPrueba()) {
            log.info("[correo] pedido {} es de prueba: no se envía notificación", pedido.getId());
            return true;
        }
        return false;
    }
}
