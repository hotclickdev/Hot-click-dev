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

    /**
     * Aviso de la solicitud. Los datos del comprador (cédula, nombre, correo) van SOLO en el correo al correo del negocio
     * y en el detalle del panel del propietario; nunca por Telegram (le llega a todo el equipo).
     */
    public void solicitada(ObligacionFacturaPedido o, String numeroPedido) {
        String base = "Subí el XML de la factura del pedido " + numeroPedido + " antes del " + o.getFechaLimite().format(FECHA)
            + " en Mi dinero, pestaña Facturas de pedidos.";
        String datos = " Datos para emitirla: cédula " + o.getReceptorCedula() + ", nombre " + o.getReceptorNombre()
            + ", correo " + o.getReceptorCorreo() + ".";
        aviso(o, "SOLICITADA", "Un comprador pidió factura electrónica del pedido " + numeroPedido, base, base + datos);
    }

    public void recordatorio(ObligacionFacturaPedido o, String numeroPedido, int dia) {
        aviso(o, "RECORDATORIO_" + dia, "Recordatorio: factura del pedido " + numeroPedido,
            "Todavía falta el XML de la factura del pedido " + numeroPedido + ". La fecha límite es el "
                + o.getFechaLimite().format(FECHA) + ". Subilo en Mi dinero, pestaña Facturas de pedidos.");
    }

    /** @return true si el negocio recibió un aviso efectivo (correo o Telegram). */
    public boolean enlaceGenerado(ObligacionFacturaPedido o, String numeroPedido, long montoCrc) {
        return aviso(o, "ENLACE", "Pago pendiente por la factura del pedido " + numeroPedido,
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

    private boolean aviso(ObligacionFacturaPedido o, String tipo, String asunto, String cuerpo) {
        return aviso(o, tipo, asunto, cuerpo, cuerpo);
    }

    /** @return true si salió al menos un canal (o el correo ya había salido antes). */
    private boolean aviso(ObligacionFacturaPedido o, String tipo, String asunto, String cuerpo, String cuerpoCorreo) {
        if (o == null) return false;
        boolean enviado = false;
        try {
            if (telegramHabilitado && telegramNegocio != null) {
                telegramNegocio.notificarFacturaPedido(o.getEmpresaId(), "🧾 *" + asunto.replaceAll("[*_`\\[\\]]", "") + "*\n\n"
                    + cuerpo.replaceAll("[*_`\\[\\]]", ""));
                enviado = true;
            }
            if (correoHabilitado && correo != null && correoLog != null && empresas != null) {
                Empresa e = empresas.findById(o.getEmpresaId()).orElse(null);
                String to = e == null ? null : e.getCorreoEmpresa();
                if (to == null || to.isBlank() || e.isEsPrueba()) return enviado;
                String tipoLog = "FACTURA_OB_" + tipo;
                if (!correoLog.reclamar(tipoLog, REF, o.getId(), NotificacionCorreoLogService.DESTINO_NEGOCIO)) return true; // ya salió antes
                try {
                    correo.send(to, asunto, "<div style=\"font-family:sans-serif;max-width:560px\"><h2>" + HtmlUtils.htmlEscape(asunto)
                        + "</h2><p>" + HtmlUtils.htmlEscape(cuerpoCorreo) + "</p></div>");
                    enviado = true;
                } catch (RuntimeException ex) {
                    log.warn("[factura-pedido] correo {} no salió a {}: {}", tipo, CorreoEnmascarado.enmascarar(to), ex.getClass().getSimpleName());
                    correoLog.liberar(tipoLog, REF, o.getId(), NotificacionCorreoLogService.DESTINO_NEGOCIO);
                }
            }
        } catch (RuntimeException e) {
            log.warn("[factura-pedido] aviso {} falló: {}", tipo, e.getClass().getSimpleName());
        }
        return enviado;
    }

    /** El correo al negocio está encendido (requisito para encender el interruptor: es el aviso que cuenta los 5 días). */
    public boolean correoActivo() { return correoHabilitado && correo != null; }
}
