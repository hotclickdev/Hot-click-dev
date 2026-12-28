package com.hotclick.service.telegram;

import com.hotclick.model.TelegramVinculacion;
import com.hotclick.model.Usuario;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.AiCopilotService;
import com.hotclick.service.TelegramClienteBotService;
import com.hotclick.service.TelegramFlujoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.hotclick.service.telegram.TelegramFlujoSupport.*;

/**
 * Flujo de consulta de clientes y cross-sell del bot de Telegram.
 * Extraído bit-idéntico de TelegramFlujoService — {@code sugerirCrossSellAsync}
 * queda anotado en la fachada y delega acá el cuerpo.
 */
@Service
public class TelegramFlujoClientesHandler {

    private static final Logger log = LoggerFactory.getLogger(TelegramFlujoClientesHandler.class);

    @Autowired private TelegramFlujoSupport          support;
    @Autowired @Lazy private TelegramFlujoService    flujo;
    @Autowired private TelegramClienteBotService     bot;
    @Autowired private UsuarioRepository             usuarioRepository;
    @Autowired private AiCopilotService              aiCopilotService;
    @Autowired private JdbcTemplate                  jdbc;
    @Autowired private TelegramClienteDetalleBuilder detalleBuilder;

    public void callback(TelegramVinculacion v, Long empresaId, String sub) {
        // La lista expone PII (teléfonos) — mismo nivel de permiso que las escrituras.
        if (support.denegarSiNoGestiona(v, empresaId)) return;

        if (sub.startsWith("pg:")) {
            Integer pg = parseEntero(sub.substring(3), 0, 10_000);
            mostrarClientes(v, empresaId, pg != null ? pg : 0);
        } else if (sub.startsWith("v:")) {
            Long clienteId = parseLong(sub.substring(2));
            if (clienteId == null) return;
            detalleBuilder.mostrarDetalle(v, empresaId, clienteId);
        } else if (sub.startsWith("ia:")) {
            Long clienteId = parseLong(sub.substring(3));
            if (clienteId == null || !support.clientePerteneceAEmpresa(clienteId, empresaId)) return;
            bot.enviarMensaje(v.getChatId(), "Analizando su historial… ✍️");
            bot.enviarAccionEscribiendo(v.getChatId());
            flujo.sugerirCrossSellAsync(v.getChatId(), empresaId, clienteId);
        }
    }

    private void mostrarClientes(TelegramVinculacion v, Long empresaId, int pagina) {
        List<Usuario> todos = usuarioRepository.findClientesByEmpresa(empresaId);
        if (todos.isEmpty()) {
            bot.enviarMensaje(v.getChatId(), "Todavía no tenés clientes registrados. Se crean al registrar una venta con cliente o desde el CRM del panel.");
            return;
        }
        // Una página fuera de rango cae a la última que existe (con 9 clientes, la 50 es la 2).
        int ultimaPagina = Math.max(0, (todos.size() - 1) / PAGINA);
        int pag = Math.min(Math.max(pagina, 0), ultimaPagina);
        int desde = pag * PAGINA;
        List<Usuario> visibles = todos.subList(desde, Math.min(desde + PAGINA, todos.size()));

        List<List<Map<String, Object>>> teclado = new ArrayList<>();
        visibles.forEach(c -> teclado.add(List.of(
            TelegramClienteBotService.boton(recortar(support.nombreCompleto(c), 40), "cli:v:" + c.getId()))));
        List<Map<String, Object>> nav = new ArrayList<>();
        if (pag > 0)                          nav.add(TelegramClienteBotService.boton("⬅️ Anterior", "cli:pg:" + (pag - 1)));
        if (desde + PAGINA < todos.size())    nav.add(TelegramClienteBotService.boton("Siguiente ➡️", "cli:pg:" + (pag + 1)));
        if (!nav.isEmpty()) teclado.add(nav);
        teclado.add(List.of(TelegramClienteBotService.boton("📋 Menú", "menu")));

        bot.enviarMensaje(v.getChatId(), "👥 *Tus clientes* (" + todos.size() + ")\nTocá uno para ver su historial:", teclado);
    }

    /**
     * Cuerpo del cross-sell. Lo invoca {@code TelegramFlujoService.sugerirCrossSellAsync}
     * ya dentro del hilo {@code @Async} (el caller entra por el proxy).
     */
    public void ejecutarCrossSell(Long chatId, Long empresaId, Long clienteId) {
        try {
            String respuesta = aiCopilotService.crossSellCliente(empresaId, clienteId);
            if (respuesta != null) {
                bot.enviarMensajeIa(chatId, respuesta, null);
                return;
            }
            String fallback = crossSellFallback(empresaId, clienteId);
            if (fallback != null) {
                bot.enviarMensaje(chatId, "La IA no está disponible en este momento — según su historial, podrías ofrecerle:\n\n" + fallback);
            } else {
                bot.enviarMensaje(chatId, "La IA no está disponible y no encontré productos relacionados con su historial para sugerir.");
            }
        } catch (Exception e) {
            log.error("[telegram-flujo] fallo cross-sell chat " + com.hotclick.service.telegram.TelegramTexto.chatEnmascarado(chatId)
                + " cliente " + clienteId, com.hotclick.service.telegram.TelegramTexto.paraLog(e));
            bot.enviarMensaje(chatId, "No pude generar sugerencias en este momento. Intentá de nuevo en unos minutos.");
        }
    }

    /** Mismo criterio de «pedido cobrado» que CrmAdminService.ESTADOS_PAGADOS. */
    private static final String ESTADOS_PAGADOS_SQL =
        "'PAGADO','CONFIRMADO','PREPARANDO','EN_PREPARACION','ENVIADO','LISTO_RETIRO','ENTREGADO','COMPLETADO'";

    private String crossSellFallback(Long empresaId, Long clienteId) {
        List<Map<String, Object>> filas = jdbc.queryForList("""
            SELECT pr.nombre_producto, pr.precio_venta, pr.precio_oferta, pr.en_oferta,
                   pr.es_personalizado, pr.modo_precio_personalizado
            FROM hot_click_producto_tb pr
            WHERE pr.fk_id_empresa = ? AND pr.fk_id_estado = 1 AND pr.visible_catalogo = TRUE
              AND pr.vendido = FALSE
              AND (pr.stock_actual - COALESCE(pr.stock_reservado, 0)) > 0
              AND pr.fk_id_categoria IN (
                  SELECT DISTINCT pr2.fk_id_categoria
                  FROM hot_click_pedido_item_tb pi
                  JOIN hot_click_pedido_tb p    ON pi.fk_id_pedido = p.id_pedido
                  JOIN hot_click_producto_tb pr2 ON pi.fk_id_producto = pr2.id_producto
                  WHERE p.fk_id_usuario_final = ? AND p.fk_id_empresa = ?
                    AND p.estado_pedido IN (%s) AND p.es_prueba = false)
              AND NOT EXISTS (
                  SELECT 1
                  FROM hot_click_pedido_item_tb pi
                  JOIN hot_click_pedido_tb p ON pi.fk_id_pedido = p.id_pedido
                  WHERE pi.fk_id_producto = pr.id_producto
                    AND p.fk_id_usuario_final = ? AND p.fk_id_empresa = ?
                    AND p.estado_pedido IN (%s) AND p.es_prueba = false)
            ORDER BY pr.id_producto DESC
            LIMIT 5
            """.formatted(ESTADOS_PAGADOS_SQL, ESTADOS_PAGADOS_SQL),
            empresaId, clienteId, empresaId, clienteId, empresaId);
        if (filas.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        filas.forEach(f -> sb.append("• ").append(esc((String) f.get("nombre_producto")))
            .append(" — ").append(precioTexto(f)).append("\n"));
        return sb.toString();
    }

    /** precio_venta siempre; con oferta vigente también el precio_oferta; «a cotizar» en vez del relleno ₡1. */
    private static String precioTexto(Map<String, Object> f) {
        Object modo = f.get("modo_precio_personalizado");
        if (Boolean.TRUE.equals(f.get("es_personalizado")) && modo != null
            && "COTIZACION".equalsIgnoreCase(String.valueOf(modo).trim())) return "a cotizar";
        Object venta = f.get("precio_venta");
        Number oferta = f.get("precio_oferta") instanceof Number n ? n : null;
        boolean hayOferta = Boolean.TRUE.equals(f.get("en_oferta")) && oferta != null && oferta.longValue() > 0
            && venta instanceof Number v && oferta.longValue() < v.longValue();
        return hayOferta ? colones(venta) + " (antes " + colones(oferta) + ")" : colones(venta);
    }
}
