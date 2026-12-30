package com.hotclick.service.email;

import com.hotclick.service.ResendEmailService;
import com.hotclick.utils.CorreoEnmascarado;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/**
 * Envío de los correos de reembolso. Corre en otro hilo ({@code @Async}) y después del commit del reembolso, así que un
 * fallo de correo nunca revierte ni rompe el reembolso: todo error se captura y se registra sin datos personales.
 *
 * <p>Interruptores, apagados por defecto: {@code hotclick.correos.reembolso-comprador.enabled} y
 * {@code hotclick.correos.reembolso-negocio.enabled}. Con el interruptor apagado no se envía nada y no se escribe el log.
 * Cada correo se reserva en {@link NotificacionCorreoLogService} antes de salir: el segundo evento del mismo pago no reenvía.
 */
@Component
public class ReembolsoCorreoEnvio {

    private static final Logger log = LoggerFactory.getLogger(ReembolsoCorreoEnvio.class);

    static final String TIPO_CONFIRMADO = "REEMBOLSO_CONFIRMADO";
    static final String TIPO_SOLICITADO = "REEMBOLSO_SOLICITADO";
    static final String REFERENCIA_PAGO = "PAGO";

    @Autowired private ResendEmailService resendEmailService;
    @Autowired private ReembolsoEmailBuilder builder;
    @Autowired private NotificacionCorreoLogService correoLog;

    @Value("${hotclick.correos.reembolso-comprador.enabled:false}")
    private boolean compradorHabilitado;

    @Value("${hotclick.correos.reembolso-negocio.enabled:false}")
    private boolean negocioHabilitado;

    /** True si algún correo de reembolso está encendido; con ambos apagados ni siquiera se prepara el aviso. */
    public boolean habilitado() {
        return compradorHabilitado || negocioHabilitado;
    }

    /** Reembolso completado (tarjeta o SINPE): correo al comprador y al negocio. */
    @Async
    public void enviarConfirmado(ReembolsoCorreoDatos d) {
        if (d == null) return;
        if (compradorHabilitado) {
            enviarAlComprador(d, TIPO_CONFIRMADO, () -> builder.asuntoCompradorConfirmado(d), () -> builder.buildCompradorConfirmado(d));
        }
        if (negocioHabilitado) {
            enviarAlNegocio(d);
        }
    }

    /** SINPE: el reembolso queda en gestión manual con ONVO; solo avisa al comprador. */
    @Async
    public void enviarSinpeEnProceso(ReembolsoCorreoDatos d) {
        if (d == null || !compradorHabilitado) return;
        enviarAlComprador(d, TIPO_SOLICITADO, () -> builder.asuntoCompradorSinpeEnProceso(d), () -> builder.buildCompradorSinpeEnProceso(d));
    }

    private void enviarAlComprador(ReembolsoCorreoDatos d, String tipo, Supplier<String> asunto, Supplier<String> html) {
        String correo = d.correoComprador();
        if (d.esPrueba() || correo == null || correo.isBlank() || correo.endsWith(".internal")) return;
        enviar(correo, tipo, NotificacionCorreoLogService.DESTINO_COMPRADOR, d, asunto, html);
    }

    private void enviarAlNegocio(ReembolsoCorreoDatos d) {
        String correo = d.correoNegocio();
        if (d.esPrueba() || correo == null || correo.isBlank()) return;
        enviar(correo, TIPO_CONFIRMADO, NotificacionCorreoLogService.DESTINO_NEGOCIO, d,
            () -> builder.asuntoNegocio(d), () -> builder.buildNegocio(d));
    }

    private void enviar(String correo, String tipo, String destino, ReembolsoCorreoDatos d,
                        Supplier<String> asunto, Supplier<String> html) {
        boolean reservado = false;
        try {
            reservado = correoLog.reclamar(tipo, REFERENCIA_PAGO, d.pagoId(), destino);
            if (!reservado) return; // ya se envió (o lo está enviando otro evento)
            resendEmailService.send(correo, asunto.get(), html.get());
            log.info("[reembolso-correo] {} enviado a {} para el pedido {}", tipo, destino, d.numeroPedido());
        } catch (RuntimeException e) {
            log.warn("[reembolso-correo] no se pudo enviar {} a {} ({}) del pedido {}: {}",
                tipo, destino, CorreoEnmascarado.enmascarar(correo), d.numeroPedido(), e.getClass().getSimpleName());
            if (reservado) liberarSinFallar(tipo, destino, d);
        }
    }

    private void liberarSinFallar(String tipo, String destino, ReembolsoCorreoDatos d) {
        try {
            correoLog.liberar(tipo, REFERENCIA_PAGO, d.pagoId(), destino);
        } catch (RuntimeException e) {
            log.warn("[reembolso-correo] no se pudo liberar la reserva de {}: {}", tipo, e.getClass().getSimpleName());
        }
    }
}
