package com.hotclick.service.email;

import com.hotclick.service.ResendEmailService;
import com.hotclick.utils.CorreoEnmascarado;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.function.Supplier;

/**
 * Envío de los correos de la fase (c): pedido cancelado por la tienda o por HotClick (comprador y negocio), factura
 * electrónica emitida (comprador), plan (prueba terminada, suspensión por impago) y comisión por verificar la
 * facturación (negocio). Los avisos corren en otro hilo ({@code @Async}) y después del commit: un fallo de correo nunca
 * revierte la cancelación, el cierre de la prueba ni la verificación. Todo error se captura y se registra sin el correo
 * en claro.
 *
 * <p>Interruptores, todos apagados por defecto: {@code hotclick.correos.cancelacion-comprador.enabled},
 * {@code ...cancelacion-negocio.enabled}, {@code ...factura-comprador.enabled}, {@code ...plan-negocio.enabled} y
 * {@code ...comision-negocio.enabled}. Apagado no envía nada ni escribe el log. Cada correo se reserva en
 * {@link NotificacionCorreoLogService} antes de salir.
 */
@Component
public class EscenariosCorreoEnvio {

    private static final Logger log = LoggerFactory.getLogger(EscenariosCorreoEnvio.class);

    static final String TIPO_CANCELADO_TIENDA = "CANCELADO_TIENDA";
    static final String TIPO_FACTURA_EMITIDA = "FACTURA_EMITIDA";
    static final String TIPO_PRUEBA_TERMINADA = "PRUEBA_TERMINADA";
    static final String TIPO_SUSPENDIDO_IMPAGO = "SUSPENDIDO_IMPAGO_";
    static final String TIPO_COMISION_APROBADA = "COMISION_APROBADA_";
    static final String TIPO_COMISION_RECHAZADA = "COMISION_RECHAZADA_";
    static final String REFERENCIA_PEDIDO = "PEDIDO";
    static final String REFERENCIA_COMPROBANTE = "COMPROBANTE";
    static final String REFERENCIA_EMPRESA = "EMPRESA";
    private static final DateTimeFormatter DIA = DateTimeFormatter.BASIC_ISO_DATE;

    @Autowired private ResendEmailService resendEmailService;
    @Autowired private CancelacionEmailBuilder cancelacionBuilder;
    @Autowired private FacturaEmailBuilder facturaBuilder;
    @Autowired private PlanEmailBuilder planBuilder;
    @Autowired private ComisionEmailBuilder comisionBuilder;
    @Autowired private NotificacionCorreoLogService correoLog;

    @Value("${hotclick.correos.cancelacion-comprador.enabled:false}")
    private boolean cancelacionCompradorHabilitado;

    @Value("${hotclick.correos.cancelacion-negocio.enabled:false}")
    private boolean cancelacionNegocioHabilitado;

    @Value("${hotclick.correos.factura-comprador.enabled:false}")
    private boolean facturaCompradorHabilitado;

    @Value("${hotclick.correos.plan-negocio.enabled:false}")
    private boolean planNegocioHabilitado;

    @Value("${hotclick.correos.comision-negocio.enabled:false}")
    private boolean comisionNegocioHabilitado;

    public boolean cancelacionCompradorHabilitado() { return cancelacionCompradorHabilitado; }

    public boolean cancelacionNegocioHabilitado() { return cancelacionNegocioHabilitado; }

    public boolean facturaCompradorHabilitado() { return facturaCompradorHabilitado; }

    public boolean planNegocioHabilitado() { return planNegocioHabilitado; }

    public boolean comisionNegocioHabilitado() { return comisionNegocioHabilitado; }

    /** La tienda o HotClick cancelaron el pedido: aviso al comprador. */
    @Async
    public void enviarCanceladoAlComprador(CancelacionCorreoDatos d) {
        if (d == null || !cancelacionCompradorHabilitado || d.esPrueba()) return;
        if (correoInvalido(d.correoComprador())) return;
        enviar(d.correoComprador(), TIPO_CANCELADO_TIENDA, NotificacionCorreoLogService.DESTINO_COMPRADOR,
            REFERENCIA_PEDIDO, d.pedidoId(), d.numeroPedido(),
            () -> cancelacionBuilder.asuntoComprador(d), () -> cancelacionBuilder.buildComprador(d));
    }

    /** La tienda o HotClick cancelaron el pedido: aviso al negocio dueño. */
    @Async
    public void enviarCanceladoAlNegocio(CancelacionCorreoDatos d) {
        if (d == null || !cancelacionNegocioHabilitado || d.esPrueba()) return;
        if (correoInvalido(d.correoNegocio())) return;
        enviar(d.correoNegocio(), TIPO_CANCELADO_TIENDA, NotificacionCorreoLogService.DESTINO_NEGOCIO,
            REFERENCIA_PEDIDO, d.pedidoId(), d.numeroPedido(),
            () -> cancelacionBuilder.asuntoNegocio(d), () -> cancelacionBuilder.buildNegocio(d));
    }

    /** Hacienda aceptó la factura o el tiquete de un pedido: aviso al comprador. */
    @Async
    public void enviarFacturaEmitida(FacturaCorreoDatos d) {
        if (d == null || !facturaCompradorHabilitado || d.esPrueba()) return;
        if (correoInvalido(d.correoComprador())) return;
        enviar(d.correoComprador(), TIPO_FACTURA_EMITIDA, NotificacionCorreoLogService.DESTINO_COMPRADOR,
            REFERENCIA_COMPROBANTE, d.comprobanteId(), d.numeroPedido(),
            () -> facturaBuilder.asunto(d), () -> facturaBuilder.build(d));
    }

    /** La prueba terminó sin pago o la tienda se suspendió por impago: aviso al negocio. */
    @Async
    public void enviarPlan(PlanCorreoDatos d) {
        if (d == null || !planNegocioHabilitado || correoInvalido(d.correoNegocio())) return;
        String tipo = d.tipo() == PlanCorreoDatos.Tipo.PRUEBA_TERMINADA
            ? TIPO_PRUEBA_TERMINADA
            : TIPO_SUSPENDIDO_IMPAGO + (d.fecha() != null ? d.fecha().format(DIA) : "");
        enviar(d.correoNegocio(), tipo, NotificacionCorreoLogService.DESTINO_NEGOCIO,
            REFERENCIA_EMPRESA, d.empresaId(), "empresa " + d.empresaId(),
            () -> planBuilder.asunto(d), () -> planBuilder.build(d));
    }

    /** Un administrador resolvió la verificación fiscal: aviso al negocio con el efecto en su comisión. */
    @Async
    public void enviarComision(ComisionCorreoDatos d, java.time.LocalDate dia) {
        if (d == null || !comisionNegocioHabilitado || !d.cambiaAlgo() || correoInvalido(d.correoNegocio())) return;
        String tipo = (d.aprobada() ? TIPO_COMISION_APROBADA : TIPO_COMISION_RECHAZADA) + (dia != null ? dia.format(DIA) : "");
        enviar(d.correoNegocio(), tipo, NotificacionCorreoLogService.DESTINO_NEGOCIO,
            REFERENCIA_EMPRESA, d.empresaId(), "empresa " + d.empresaId(),
            () -> comisionBuilder.asunto(d), () -> comisionBuilder.build(d));
    }

    private static boolean correoInvalido(String correo) {
        return correo == null || correo.isBlank() || correo.endsWith(".internal");
    }

    private boolean enviar(String correo, String tipo, String destino, String referenciaTipo, Long referenciaId,
                           String etiqueta, Supplier<String> asunto, Supplier<String> html) {
        boolean reservado = false;
        try {
            reservado = correoLog.reclamar(tipo, referenciaTipo, referenciaId, destino);
            if (!reservado) return false; // ya se envió (o lo está enviando otro evento)
            resendEmailService.send(correo, asunto.get(), html.get());
            log.info("[correo-escenario] {} enviado a {} ({})", tipo, destino, etiqueta);
            return true;
        } catch (RuntimeException e) {
            log.warn("[correo-escenario] no se pudo enviar {} a {} ({}) ({}): {}",
                tipo, destino, CorreoEnmascarado.enmascarar(correo), etiqueta, e.getClass().getSimpleName());
            if (reservado) liberarSinFallar(tipo, referenciaTipo, referenciaId, destino);
            return false;
        }
    }

    private void liberarSinFallar(String tipo, String referenciaTipo, Long referenciaId, String destino) {
        try {
            correoLog.liberar(tipo, referenciaTipo, referenciaId, destino);
        } catch (RuntimeException e) {
            log.warn("[correo-escenario] no se pudo liberar la reserva de {}: {}", tipo, e.getClass().getSimpleName());
        }
    }
}
