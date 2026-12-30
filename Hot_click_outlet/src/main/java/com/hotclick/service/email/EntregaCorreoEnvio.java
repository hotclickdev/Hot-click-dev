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
 * Envío de los correos de entrega (comprador) y de dinero liberado (negocio). Los avisos de evento corren en otro hilo
 * ({@code @Async}) y después del commit: un fallo de correo nunca revierte la entrega ni la acreditación. Todo error se
 * captura y se registra sin el correo en claro.
 *
 * <p>Interruptores, apagados por defecto: {@code hotclick.correos.entrega-comprador.enabled} (entregado, confirmá que
 * lo recibiste y su recordatorio) y {@code hotclick.correos.liberacion-negocio.enabled}. Apagado no envía nada ni
 * escribe el log. Cada correo se reserva en {@link NotificacionCorreoLogService} antes de salir.
 */
@Component
public class EntregaCorreoEnvio {

    private static final Logger log = LoggerFactory.getLogger(EntregaCorreoEnvio.class);

    static final String TIPO_ENTREGADO = "ENTREGADO";
    static final String TIPO_CONFIRMAR_RECIBIDO = "CONFIRMAR_RECIBIDO";
    static final String TIPO_RECORDATORIO = "RECORDATORIO_RECIBIDO_";
    static final String TIPO_DINERO_LIBERADO = "DINERO_LIBERADO";
    static final String REFERENCIA_PEDIDO = "PEDIDO";
    /** Tope de recordatorios por pedido (a los 3 y a los 7 días). */
    public static final int MAX_RECORDATORIOS = 2;

    @Autowired private ResendEmailService resendEmailService;
    @Autowired private EntregaEmailBuilder entregaBuilder;
    @Autowired private LiberacionEmailBuilder liberacionBuilder;
    @Autowired private NotificacionCorreoLogService correoLog;

    @Value("${hotclick.correos.entrega-comprador.enabled:false}")
    private boolean compradorHabilitado;

    @Value("${hotclick.correos.liberacion-negocio.enabled:false}")
    private boolean negocioHabilitado;

    public boolean compradorHabilitado() {
        return compradorHabilitado;
    }

    public boolean negocioHabilitado() {
        return negocioHabilitado;
    }

    /** El negocio marcó el pedido entregado: envío propio pide confirmar; el resto recibe «fue entregado». */
    @Async
    public void enviarEntregado(EntregaCorreoDatos d) {
        if (d == null || !compradorHabilitado) return;
        if (d.envioPropio()) {
            enviarAlComprador(d, TIPO_CONFIRMAR_RECIBIDO,
                () -> entregaBuilder.asuntoConfirmarRecibido(d), () -> entregaBuilder.buildConfirmarRecibido(d));
        } else {
            enviarAlComprador(d, TIPO_ENTREGADO,
                () -> entregaBuilder.asuntoEntregado(d), () -> entregaBuilder.buildEntregado(d));
        }
    }

    /**
     * Recordatorio {@code numero} (1 o 2) de confirmar el recibido. Síncrono: lo llama el job diario.
     *
     * @return true si salió el correo en esta llamada
     */
    public boolean enviarRecordatorio(EntregaCorreoDatos d, int numero) {
        if (d == null || !compradorHabilitado || !d.envioPropio() || numero < 1 || numero > MAX_RECORDATORIOS) return false;
        return enviarAlComprador(d, TIPO_RECORDATORIO + numero,
            () -> entregaBuilder.asuntoRecordatorio(d), () -> entregaBuilder.buildRecordatorio(d));
    }

    /** El comprador confirmó el recibido y el ledger acreditó dinero al negocio en esa misma transacción. */
    @Async
    public void enviarDineroLiberado(LiberacionCorreoDatos d) {
        if (d == null || !negocioHabilitado || d.esPrueba() || d.montoLiberado() <= 0) return;
        String correo = d.correoNegocio();
        if (correo == null || correo.isBlank()) return;
        enviar(correo, TIPO_DINERO_LIBERADO, NotificacionCorreoLogService.DESTINO_NEGOCIO, d.pedidoId(), d.numeroPedido(),
            () -> liberacionBuilder.asunto(d), () -> liberacionBuilder.build(d));
    }

    private boolean enviarAlComprador(EntregaCorreoDatos d, String tipo, Supplier<String> asunto, Supplier<String> html) {
        String correo = d.correoComprador();
        if (d.esPrueba() || correo == null || correo.isBlank() || correo.endsWith(".internal")) return false;
        return enviar(correo, tipo, NotificacionCorreoLogService.DESTINO_COMPRADOR, d.pedidoId(), d.numeroPedido(), asunto, html);
    }

    private boolean enviar(String correo, String tipo, String destino, Long pedidoId, String numeroPedido,
                           Supplier<String> asunto, Supplier<String> html) {
        boolean reservado = false;
        try {
            reservado = correoLog.reclamar(tipo, REFERENCIA_PEDIDO, pedidoId, destino);
            if (!reservado) return false; // ya se envió (o lo está enviando otro evento)
            resendEmailService.send(correo, asunto.get(), html.get());
            log.info("[entrega-correo] {} enviado a {} para el pedido {}", tipo, destino, numeroPedido);
            return true;
        } catch (RuntimeException e) {
            log.warn("[entrega-correo] no se pudo enviar {} a {} ({}) del pedido {}: {}",
                tipo, destino, CorreoEnmascarado.enmascarar(correo), numeroPedido, e.getClass().getSimpleName());
            if (reservado) liberarSinFallar(tipo, destino, pedidoId);
            return false;
        }
    }

    private void liberarSinFallar(String tipo, String destino, Long pedidoId) {
        try {
            correoLog.liberar(tipo, REFERENCIA_PEDIDO, pedidoId, destino);
        } catch (RuntimeException e) {
            log.warn("[entrega-correo] no se pudo liberar la reserva de {}: {}", tipo, e.getClass().getSimpleName());
        }
    }
}
