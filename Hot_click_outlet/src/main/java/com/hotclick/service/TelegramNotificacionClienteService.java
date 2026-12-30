package com.hotclick.service;

import com.hotclick.model.TelegramVinculacion;
import com.hotclick.repository.TelegramVinculacionRepository;
import com.hotclick.security.RateLimiter;
import com.hotclick.sse.StockCambioEvent;
import com.hotclick.utils.FormatoColones;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Notificaciones proactivas por Telegram a los dueños/equipo de cada negocio.
 *
 * Destinatarios: todas las vinculaciones ACTIVAS de miembros activos de la
 * empresa (query con join a hot_click_miembro_empresa_tb — si el propietario
 * desactiva a un empleado, deja de recibir avisos automáticamente).
 *
 * Eventos:
 *  - Venta (tienda online o POS)         → hook en PedidoService / PosController / PosQrService
 *  - Stock bajo (cruza el mínimo) / agotado → StockCambioEvent post-commit
 *
 * Los avisos de stock se deduplican con RateLimiter (1 aviso por producto cada
 * 24h) para no bombardear al dueño en cada venta del mismo producto.
 * Todo es fail-safe: un fallo de Telegram jamás afecta la venta.
 */
@Service
public class TelegramNotificacionClienteService {

    private static final Logger log = LoggerFactory.getLogger(TelegramNotificacionClienteService.class);

    @Autowired private TelegramVinculacionRepository vinculacionRepository;
    @Autowired private TelegramClienteBotService     bot;
    @Autowired private RateLimiter                   rateLimiter;
    @Autowired private JdbcTemplate                  jdbc;
    @Autowired private com.hotclick.service.telegram.TelegramFlujoSupport flujoSupport;

    /** Teléfono de soporte para los avisos. Sin default: vacío ⇒ se omite la línea. */
    @org.springframework.beans.factory.annotation.Value("${hotclick.soporte.telefono:}")
    private String telefonoSoporte;

    // ── Venta ─────────────────────────────────────────────────────────────────

    @Async
    public void notificarVenta(Long empresaId, String numeroPedido, Integer total,
                               String metodoPago, String cliente, String origen) {
        notificarVenta(empresaId, numeroPedido, total, metodoPago, cliente, origen, null);
    }

    @Async
    public void notificarVenta(Long empresaId, String numeroPedido, Integer total,
                               String metodoPago, String cliente, String origen, String detalle) {
        if (!bot.isConfigured() || empresaId == null) return;
        try {
            StringBuilder texto = new StringBuilder(tituloVenta(origen))
                .append("\n\nPedido: *").append(esc(numeroPedido)).append("*\n")
                .append("Cliente: ").append(esc(cliente != null ? cliente : "Mostrador")).append("\n");
            if (detalle != null && !detalle.isBlank()) texto.append(detalle).append('\n');
            texto.append("Total: *").append(FormatoColones.colones(total)).append("*\n")
                .append("Pago: ").append(esc(metodoPago != null ? metodoPago : "—"));
            enviarATodos(empresaId, texto.toString());
        } catch (Exception e) {
            log.error("[telegram-notif] fallo notificando venta {} — {}", numeroPedido, e.getClass().getSimpleName());
        }
    }

    private static String tituloVenta(String origen) {
        if ("POS".equals(origen)) return "💵 *Venta en el punto de venta*";
        if ("MANUAL".equals(origen)) return "📝 *Venta registrada por el negocio*";
        return "🛒 *Nueva venta en tu tienda*";
    }

    // ── Factura del negocio a HotClick (Fase 2 fiscal) ───────────────────────────────────────────────────────

    /** Recordatorio de enviar la factura de la quincena. Sin montos ni cédulas en el texto. */
    @Async
    public void notificarRecordatorioFacturaHotclick(Long empresaId, long diasRestantes) {
        if (!bot.isConfigured() || empresaId == null) return;
        try {
            String plazo = diasRestantes > 0 ? "Te quedan *" + diasRestantes + "* día(s)." : "El plazo ya venció.";
            enviarATodos(empresaId, "🧾 *Enviá tu factura de la quincena a HotClick*\n\n" + plazo
                + "\nSubí el XML en Mi dinero, pestaña Factura a HotClick.");
        } catch (Exception e) {
            log.error("[telegram-notif] fallo recordando factura empresa={} — {}", empresaId, e.getClass().getSimpleName());
        }
    }

    // ── Factura de pedido (recargo diferido, V299) ─────────────────────────────────────────────────────────

    /** Aviso de texto libre ya armado por el servidor (sin datos del comprador). Apagado desde quien lo llama. */
    @Async
    public void notificarFacturaPedido(Long empresaId, String texto) {
        if (!bot.isConfigured() || empresaId == null || texto == null) return;
        try {
            enviarATodos(empresaId, texto);
        } catch (Exception e) {
            log.error("[telegram-notif] fallo avisando factura de pedido empresa={} — {}", empresaId, e.getClass().getSimpleName());
        }
    }

    // ── Aprobación de productos / promociones ──────────────────────────────────

    @Async
    public void notificarSolicitudEnviada(Long empresaId, String tipoLabel, String nombreItem) {
        if (!bot.isConfigured() || empresaId == null) return;
        try {
            String texto = "📝 *Solicitud enviada*\n\n"
                + tipoLabel + " *" + esc(nombreItem) + "* fue enviado a revisión. "
                + "Te avisamos apenas el equipo de HOTCLICK lo revise.";
            enviarATodos(empresaId, texto);
        } catch (Exception e) {
            log.error("[telegram-notif] fallo notificando solicitud enviada {} — {}", nombreItem, e.getClass().getSimpleName());
        }
    }

    @Async
    public void notificarSolicitudAprobada(Long empresaId, String tipoLabel, String nombreItem) {
        if (!bot.isConfigured() || empresaId == null) return;
        try {
            String texto = "✅ *" + tipoLabel.replaceFirst("^Tu ", "") + " aprobado*\n\n"
                + "*" + esc(nombreItem) + "* ya está publicado.";
            enviarATodos(empresaId, texto);
        } catch (Exception e) {
            log.error("[telegram-notif] fallo notificando aprobación {} — {}", nombreItem, e.getClass().getSimpleName());
        }
    }

    @Async
    public void notificarSolicitudRevision(Long empresaId, String tipoLabel, String nombreItem, String comentario) {
        if (!bot.isConfigured() || empresaId == null) return;
        try {
            String texto = textoRevision(tipoLabel, nombreItem, comentario, telefonoSoporte);
            enviarATodos(empresaId, texto);
        } catch (Exception e) {
            log.error("[telegram-notif] fallo notificando revisión {} — {}", nombreItem, e.getClass().getSimpleName());
        }
    }

    static String textoRevision(String tipoLabel, String nombreItem, String comentario, String telefono) {
        String texto = "🔧 *Se necesitan ajustes*\n\n"
            + tipoLabel + " *" + esc(nombreItem) + "* necesita algunos cambios antes de publicarse."
            + (comentario != null && !comentario.isBlank() ? "\n\n" + esc(comentario) : "");
        if (telefono != null && !telefono.isBlank()) {
            texto += "\n\nSi tenés dudas, escribinos al *" + esc(telefono.trim()) + "*.";
        }
        return texto;
    }

    @Async
    public void notificarProductoModerado(Long empresaId, String nombreProducto, boolean pausado, String notas) {
        if (!bot.isConfigured() || empresaId == null) return;
        try {
            StringBuilder texto = new StringBuilder();
            if (pausado) {
                texto.append("⏸ *Producto pausado*\n\n")
                    .append("*").append(esc(nombreProducto)).append("* quedó oculto del catálogo.");
            } else {
                texto.append("👁 *Aviso sobre tu producto*\n\n")
                    .append("*").append(esc(nombreProducto)).append("*");
            }
            if (notas != null && !notas.isBlank()) {
                texto.append("\n\n").append(esc(notas));
            }
            texto.append("\n\nPausado no es rechazo del negocio. Revisá el producto en tu panel.");
            enviarATodos(empresaId, texto.toString());
        } catch (Exception e) {
            log.error("[telegram-notif] fallo notificando producto moderado {} — {}", nombreProducto, e.getClass().getSimpleName());
        }
    }

    // ── Garantía ──────────────────────────────────────────────────────────────

    /** Un comprador pidió garantía de un producto del negocio. Sin datos personales del comprador. */
    @Async
    public void notificarGarantiaSolicitada(Long empresaId, String nombreProducto, String numeroPedido) {
        if (!bot.isConfigured() || empresaId == null) return;
        try {
            enviarATodos(empresaId, textoGarantia(nombreProducto, numeroPedido));
        } catch (Exception e) {
            log.error("[telegram-notif] fallo notificando garantía empresa={} — {}", empresaId, e.getClass().getSimpleName());
        }
    }

    public static String textoGarantia(String nombreProducto, String numeroPedido) {
        StringBuilder texto = new StringBuilder("🛠 *Nueva solicitud de garantía*\n\n");
        texto.append("Producto: *").append(esc(nombreProducto != null ? nombreProducto : "—")).append("*");
        if (numeroPedido != null && !numeroPedido.isBlank()) {
            texto.append("\nPedido: *").append(esc(numeroPedido)).append("*");
        }
        texto.append("\n\nRevisala en tu panel, en Pedidos, y cambiá el estado para que el comprador vea el avance.");
        return texto.toString();
    }

    // ── Stock bajo / agotado (post-commit del cambio de stock) ────────────────

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onStockCambio(StockCambioEvent evento) {
        if (!bot.isConfigured() || evento.getEmpresaId() == null) return;
        try {
            int stock = evento.getStockActual() != null ? evento.getStockActual() : 0;

            if (stock <= 0) {
                // 1 aviso de agotado por producto cada 24h
                if (!rateLimiter.tryAcquire("tg:agotado:" + evento.getProductoId(), 1, 86_400)) return;
                String nombre = nombreProducto(evento.getProductoId());
                if (nombre == null) return;
                enviarAQuienVeExistencias(evento.getEmpresaId(),
                    "🚫 *Producto agotado*\n\n*" + esc(nombre) + "* se quedó sin unidades y ya no aparece en el catálogo. Reponelo para seguir vendiendo.");
                return;
            }

            Integer minimo = stockMinimo(evento.getProductoId());
            if (minimo == null || stock > minimo) return;
            if (!rateLimiter.tryAcquire("tg:stockbajo:" + evento.getProductoId(), 1, 86_400)) return;

            String nombre = nombreProducto(evento.getProductoId());
            if (nombre == null) return;
            enviarAQuienVeExistencias(evento.getEmpresaId(),
                "⚠️ *Stock bajo*\n\nDe *" + esc(nombre) + "* quedan *" + stock + "* unidades (mínimo: " + minimo + ").");
        } catch (Exception e) {
            log.error("[telegram-notif] fallo notificando stock producto {} — {}", evento.getProductoId(), e.getClass().getSimpleName());
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void enviarATodos(Long empresaId, String texto) {
        enviar(vinculacionRepository.findActivasPorEmpresa(empresaId), texto);
    }

    /** Los avisos de existencias no le llegan a quien el dueño se las ocultó. */
    private void enviarAQuienVeExistencias(Long empresaId, String texto) {
        enviar(vinculacionRepository.findActivasPorEmpresa(empresaId).stream()
            .filter(v -> !flujoSupport.oculta(v.getUsuario(), empresaId,
                com.hotclick.security.VisibilidadEmpleado.Dato.EXISTENCIAS))
            .toList(), texto);
    }

    private void enviar(List<TelegramVinculacion> destinatarios, String texto) {
        Set<Long> chats = new HashSet<>();
        for (TelegramVinculacion v : destinatarios) {
            Long chatId = v.getChatId();
            if (chatId == null || !chats.add(chatId)) continue;
            bot.enviarMensaje(chatId, texto);
        }
    }

    private String nombreProducto(Long productoId) {
        List<Map<String, Object>> filas = jdbc.queryForList(
            "SELECT nombre_producto FROM hot_click_producto_tb WHERE id_producto = ?", productoId);
        return filas.isEmpty() ? null : String.valueOf(filas.get(0).get("nombre_producto"));
    }

    private Integer stockMinimo(Long productoId) {
        List<Map<String, Object>> filas = jdbc.queryForList(
            "SELECT COALESCE(stock_minimo, 3) AS minimo FROM hot_click_producto_tb WHERE id_producto = ?", productoId);
        return filas.isEmpty() ? null : ((Number) filas.get(0).get("minimo")).intValue();
    }

    private static String esc(String s) {
        return s == null ? "" : s.replaceAll("[*_`\\[\\]]", "");
    }
}
