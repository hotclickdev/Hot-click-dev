package com.hotclick.scheduler;

import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.TelegramVinculacion;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.TelegramVinculacionRepository;
import com.hotclick.service.TelegramClienteBotService;
import com.hotclick.service.telegram.TelegramFlujoSupport;
import com.hotclick.utils.Constants;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Chequeo semanal de inventario por Telegram — lunes 9:00 AM hora de Costa Rica.
 *
 * A cada usuario vinculado (con empresa activa) le manda la lista de productos
 * a confirmar con botones:
 *   - "Todo correcto"  → no toca nada
 *   - "Ajustar <producto>" → el bot pide la cantidad real y fija el stock
 *     (solo PROPIETARIO/ADMIN; el ajuste queda auditado en movimiento_stock)
 *
 * Selección de productos: si el negocio tiene ≤10 activos van todos; si tiene
 * más, prioriza los de stock bajo y luego los de menos existencias (máx 10).
 *
 * ShedLock: en multi-instancia solo un pod ejecuta el envío.
 */
@Component
public class TelegramInventarioScheduler {

    private static final Logger log = LoggerFactory.getLogger(TelegramInventarioScheduler.class);
    private static final int MAX_PRODUCTOS = 10;

    private final TelegramVinculacionRepository vinculacionRepository;
    private final MiembroEmpresaRepository      miembroEmpresaRepository;
    private final TelegramClienteBotService     bot;
    private final JdbcTemplate                  jdbc;

    private final TelegramFlujoSupport          flujoSupport;

    public TelegramInventarioScheduler(TelegramVinculacionRepository vinculacionRepository,
                                       MiembroEmpresaRepository miembroEmpresaRepository,
                                       TelegramClienteBotService bot,
                                       JdbcTemplate jdbc,
                                       TelegramFlujoSupport flujoSupport) {
        this.vinculacionRepository    = vinculacionRepository;
        this.miembroEmpresaRepository = miembroEmpresaRepository;
        this.bot                      = bot;
        this.jdbc                     = jdbc;
        this.flujoSupport             = flujoSupport;
    }

    @Scheduled(cron = "0 0 9 * * MON", zone = "America/Costa_Rica")
    @SchedulerLock(name = "telegram_chequeo_inventario", lockAtMostFor = "PT30M", lockAtLeastFor = "PT5M")
    public void enviarChequeoSemanal() {
        if (!bot.isConfigured()) return;
        long inicio = System.currentTimeMillis();
        int enviados = 0;

        Set<Long> chats = new HashSet<>();
        for (TelegramVinculacion v : vinculacionRepository.findByEstadoAndChatIdIsNotNull(TelegramVinculacion.ACTIVA)) {
            try {
                if (v.getEmpresaActivaId() == null || v.getChatId() == null) continue;
                if (chats.contains(v.getChatId())) continue;
                if (enviarChequeoA(v)) {
                    chats.add(v.getChatId());
                    enviados++;
                }
            } catch (Exception e) {
                log.error("[telegram-chequeo] fallo con chat {} — {}", com.hotclick.service.telegram.TelegramTexto.chatEnmascarado(v.getChatId()), e.getClass().getSimpleName());
            }
        }
        log.info("[telegram-chequeo] {} chequeos enviados en {} ms", enviados, System.currentTimeMillis() - inicio);
    }

    /** N1 área 8: un miembro revocado del bot para esa empresa no recibe el chequeo. */
    private boolean bloqueadoEnEmpresaActiva(TelegramVinculacion v) {
        if (v.getUsuario() == null || v.getEmpresaActivaId() == null) return false;
        Integer n = jdbc.queryForObject(
            "SELECT COUNT(*) FROM hot_click_telegram_bloqueo_empresa_tb WHERE usuario_id = ? AND empresa_id = ?",
            Integer.class, v.getUsuario().getId(), v.getEmpresaActivaId());
        return n != null && n > 0;
    }

    /** Visible para tests. Retorna true si se envió (la empresa tenía productos). */
    public boolean enviarChequeoA(TelegramVinculacion v) {
        if (v.getUsuario() == null || v.getEmpresaActivaId() == null) return false;
        Integer estado = jdbc.queryForObject(
            "SELECT fk_id_estado FROM hot_click_usuario_tb WHERE id_usuario = ?",
            Integer.class, v.getUsuario().getId());
        if (!Integer.valueOf(Constants.ESTADO_ACTIVO).equals(estado)) return false;
        if (bloqueadoEnEmpresaActiva(v)) return false;
        if (enPausa(v)) return false;
        Optional<MiembroEmpresa> miembro = miembroEmpresaRepository
            .findByUsuarioIdAndEmpresaIdAndEstado(v.getUsuario().getId(), v.getEmpresaActivaId(), 1);
        if (miembro.isEmpty()) return false;
        if (flujoSupport.oculta(v.getUsuario(), v.getEmpresaActivaId(),
                com.hotclick.security.VisibilidadEmpleado.Dato.EXISTENCIAS)) return false;
        String rol = miembro.get().getRolEnEmpresa();
        boolean puedeAjustar = "PROPIETARIO".equals(rol) || "ADMIN".equals(rol);

        List<Map<String, Object>> productos = productosAConfirmar(v.getEmpresaActivaId());
        if (productos.isEmpty()) return false;

        StringBuilder sb = new StringBuilder("📋 *Chequeo semanal de inventario*\n\nSegún el sistema tenés:\n");
        List<List<Map<String, Object>>> teclado = new ArrayList<>();
        teclado.add(List.of(TelegramClienteBotService.boton("✅ Todo correcto", "chkok")));

        for (Map<String, Object> p : productos) {
            String nombre = String.valueOf(p.get("nombre_producto"));
            String sku = TelegramFlujoSupport.skuTexto(p.get("sku"));
            sb.append("• ").append(esc(TelegramFlujoSupport.nombreConSku(nombre, sku)))
                .append(" — *").append(p.get("stock_actual")).append("*\n");
            if (puedeAjustar) {
                String etiqueta = "✏️ " + TelegramFlujoSupport.etiquetaConSku(nombre, sku, 30);
                teclado.add(List.of(TelegramClienteBotService.boton(etiqueta, "chk:" + p.get("id_producto"))));
            }
        }
        if (puedeAjustar) {
            sb.append("\n¿Coincide con lo que tenés físicamente? Si algo no calza, tocá el producto y escribí la cantidad real.");
        }

        bot.enviarMensaje(v.getChatId(), sb.toString(), teclado);
        return true;
    }

    /** Vinculación en pausa (actividad sospechosa) no recibe nada hasta que venza. */
    private boolean enPausa(TelegramVinculacion v) {
        return v.getPausadoHasta() != null
            && LocalDateTime.now(Constants.ZONA_CR).isBefore(v.getPausadoHasta());
    }

    private List<Map<String, Object>> productosAConfirmar(Long empresaId) {
        // Prioriza stock bajo, luego menor existencia; con pocos productos entra todo
        return jdbc.queryForList("""
            SELECT id_producto, nombre_producto, stock_actual, sku
            FROM hot_click_producto_tb
            WHERE fk_id_empresa = ? AND fk_id_estado = 1 AND COALESCE(es_personalizado, false) = false
            ORDER BY CASE WHEN stock_actual <= COALESCE(stock_minimo, 3) THEN 0 ELSE 1 END,
                     stock_actual ASC, id_producto ASC
            LIMIT ?
            """, empresaId, MAX_PRODUCTOS);
    }

    private String esc(String s) {
        return s == null ? "" : s.replaceAll("[*_`\\[\\]]", "");
    }
}
