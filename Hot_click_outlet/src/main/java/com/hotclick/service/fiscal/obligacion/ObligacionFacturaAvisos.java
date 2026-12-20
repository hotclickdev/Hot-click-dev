package com.hotclick.service.fiscal.obligacion;

import com.hotclick.model.Empresa;
import com.hotclick.model.ObligacionFacturaPedido;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.ResendEmailService;
import com.hotclick.service.TelegramNotificacionClienteService;
import com.hotclick.service.TelegramService;
import com.hotclick.service.email.NotificacionCorreoLogService;
import com.hotclick.utils.CorreoEnmascarado;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.time.format.DateTimeFormatter;

/**
 * Avisos de la obligación de factura. El aviso en el panel es obligatorio y no pasa por acá (el panel lee el estado).
 * Correo y Telegram al negocio nacen APAGADOS: {@code hotclick.correos.factura-obligacion-negocio.enabled} y
 * {@code hotclick.telegram.factura-obligacion-negocio.enabled}. Las alertas al admin salen siempre (Telegram + log).
 * Nunca lanza: un fallo de aviso no frena el ciclo. Tono informativo, sin multas ni amenazas.
 */
@Component
public class ObligacionFacturaAvisos {

    private static final Logger log = LoggerFactory.getLogger(ObligacionFacturaAvisos.class);
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    static final String REF = "OBLIGACION_FACTURA";

    @Value("${hotclick.correos.factura-obligacion-negocio.enabled:false}")
    private boolean correoHabilitado;
    @Value("${hotclick.telegram.factura-obligacion-negocio.enabled:false}")
    private boolean telegramHabilitado;

    @Autowired(required = false) private ResendEmailService correo;
    @Autowired(required = false) private NotificacionCorreoLogService correoLog;
    @Autowired(required = false) private TelegramNotificacionClienteService telegramNegocio;
    @Autowired(required = false) private TelegramService telegramAdmin;
    @Autowired(required = false) private EmpresaRepository empresas;

    void setCanalesParaTest(boolean correo, boolean telegram) { this.correoHabilitado = correo; this.telegramHabilitado = telegram; }

    public void solicitada(ObligacionFacturaPedido o, String numeroPedido) {
        aviso(o, "SOLICITADA", "Un comprador pidió factura electrónica del pedido " + numeroPedido,
            "Subí el XML de la factura del pedido " + numeroPedido + " antes del " + o.getFechaLimite().format(FECHA)
                + " en Mi dinero, pestaña Facturas de pedidos.");
    }

    public void recordatorio(ObligacionFacturaPedido o, String numeroPedido, int dia) {
        aviso(o, "RECORDATORIO_" + dia, "Recordatorio: factura del pedido " + numeroPedido,
            "Todavía falta el XML de la factura del pedido " + numeroPedido + ". La fecha límite es el "
                + o.getFechaLimite().format(FECHA) + ". Subilo en Mi dinero, pestaña Facturas de pedidos.");
    }

    public void enlaceGenerado(ObligacionFacturaPedido o, String numeroPedido, long montoCrc) {
        aviso(o, "ENLACE", "Pago pendiente por la factura del pedido " + numeroPedido,
            "Pasó el plazo para subir la factura del pedido " + numeroPedido + ". Generamos un enlace de pago por ₡"
                + montoCrc + " desde tu panel. Si se paga en 5 días tu tienda sigue activa sin cambios.");
    }

    public void suspendido(ObligacionFacturaPedido o, String numeroPedido) {
        aviso(o, "SUSPENDIDO", "Tu tienda está en pausa por un pago pendiente",
            "Tu tienda no se muestra y la caja está en pausa hasta pagar el enlace pendiente (pedido " + numeroPedido
                + "). Al pagarlo se reactiva sola. Seguís pudiendo entrar al panel y entregar pedidos en curso.");
    }

    public void reactivado(ObligacionFacturaPedido o, String numeroPedido) {
        aviso(o, "REACTIVADO", "Tu tienda volvió a estar activa", "Recibimos el pago. Tu tienda y tu caja están activas otra vez.");
    }

    /** Alerta interna para el administrador de la plataforma. Sin datos personales del comprador. */
    public void alertaAdmin(String texto) {
        log.warn("[ALERTA-FACTURA-PEDIDO] {}", texto);
        try {
            if (telegramAdmin != null) telegramAdmin.enviar("Factura de pedido: " + texto);
        } catch (RuntimeException e) {
            log.warn("[factura-pedido] no se pudo enviar la alerta al admin: {}", e.getClass().getSimpleName());
        }
    }

    private void aviso(ObligacionFacturaPedido o, String tipo, String asunto, String cuerpo) {
        if (o == null) return;
        try {
            if (telegramHabilitado && telegramNegocio != null) {
                telegramNegocio.notificarFacturaPedido(o.getEmpresaId(), "🧾 *" + asunto.replaceAll("[*_`\\[\\]]", "") + "*\n\n"
                    + cuerpo.replaceAll("[*_`\\[\\]]", ""));
            }
            if (correoHabilitado && correo != null && correoLog != null && empresas != null) {
                Empresa e = empresas.findById(o.getEmpresaId()).orElse(null);
                String to = e == null ? null : e.getCorreoEmpresa();
                if (to == null || to.isBlank() || e.isEsPrueba()) return;
                String tipoLog = "FACTURA_OB_" + tipo;
                if (!correoLog.reclamar(tipoLog, REF, o.getId(), NotificacionCorreoLogService.DESTINO_NEGOCIO)) return;
                try {
                    correo.send(to, asunto, "<div style=\"font-family:sans-serif;max-width:560px\"><h2>" + HtmlUtils.htmlEscape(asunto)
                        + "</h2><p>" + HtmlUtils.htmlEscape(cuerpo) + "</p></div>");
                } catch (RuntimeException ex) {
                    log.warn("[factura-pedido] correo {} no salió a {}: {}", tipo, CorreoEnmascarado.enmascarar(to), ex.getClass().getSimpleName());
                    correoLog.liberar(tipoLog, REF, o.getId(), NotificacionCorreoLogService.DESTINO_NEGOCIO);
                }
            }
        } catch (RuntimeException e) {
            log.warn("[factura-pedido] aviso {} falló: {}", tipo, e.getClass().getSimpleName());
        }
    }
}
