package com.hotclick.service.telegram;

import com.hotclick.model.TelegramVinculacion;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.TelegramVinculacionRepository;
import com.hotclick.security.VisibilidadEmpleado.Dato;
import com.hotclick.service.StockService;
import com.hotclick.service.TelegramClienteBotService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class TelegramStockCheckService {

    private static final Logger log = LoggerFactory.getLogger(TelegramStockCheckService.class);

    public static final String CTX_AJUSTE = "AJUSTE:";
    private static final int PAGINA = TelegramFlujoSupport.PAGINA;

    @Autowired private JdbcTemplate                  jdbc;
    @Autowired private TelegramVinculacionRepository vinculacionRepository;
    @Autowired private MiembroEmpresaRepository      miembroEmpresaRepository;
    @Autowired private TelegramClienteBotService     bot;
    @Autowired private StockService                  stockService;
    @Autowired private TelegramEmpresaContextService empresaContext;
    @Autowired private TelegramDatosQueryService     datosQuery;
    @Autowired private TelegramFlujoSupport          flujoSupport;

    public void mostrarListaModificar(TelegramVinculacion v, int pagina) {
        Long empresaId = empresaContext.empresaValidada(v);
        if (empresaId == null) return;
        if (pagina < 0) pagina = 0;
        if (denegarAjuste(v, empresaId)) return;

        long offset = (long) pagina * PAGINA;
        List<Map<String, Object>> filas = jdbc.queryForList("""
            SELECT id_producto, nombre_producto, stock_actual, sku
            FROM hot_click_producto_tb
            WHERE fk_id_empresa = ? AND fk_id_estado = 1
            ORDER BY nombre_producto ASC, id_producto ASC
            LIMIT ? OFFSET ?
            """, empresaId, PAGINA + 1, offset);

        if (filas.isEmpty() && pagina > 0) {
            mostrarListaModificar(v, 0);
            return;
        }

        if (filas.isEmpty() && pagina == 0) {
            bot.enviarMensaje(v.getChatId(), "No tenés productos activos para modificar.",
                TelegramTeclado.soloMenu());
            return;
        }

        boolean hayMas = filas.size() > PAGINA;
        List<List<Map<String, Object>>> teclado = new ArrayList<>();
        filas.stream().limit(PAGINA).forEach(p -> teclado.add(List.of(
            TelegramClienteBotService.boton(etiquetaProducto(p), "chk:" + p.get("id_producto")))));

        List<Map<String, Object>> nav = new ArrayList<>();
        if (pagina > 0) nav.add(TelegramClienteBotService.boton("⬅️ Anterior", "inv:pg:" + (pagina - 1)));
        if (hayMas) nav.add(TelegramClienteBotService.boton("Siguiente ➡️", "inv:pg:" + (pagina + 1)));
        if (!nav.isEmpty()) teclado.add(nav);

        bot.enviarMensaje(v.getChatId(),
            "✏️ *Modificar unidades*\n\nTocá un producto e indicá cuántas unidades tenés realmente.",
            TelegramTeclado.conMenu(teclado));
    }

    public void iniciarAjuste(TelegramVinculacion v, String idCrudo) {
        Long empresaId = empresaContext.empresaValidada(v);
        if (empresaId == null) return;
        long productoId;
        try {
            productoId = Long.parseLong(idCrudo);
        } catch (NumberFormatException e) {
            return;
        }
        if (denegarAjuste(v, empresaId)) return;
        List<Map<String, Object>> filas = jdbc.queryForList(
            "SELECT nombre_producto, stock_actual, sku, fk_id_estado FROM hot_click_producto_tb WHERE id_producto = ? AND fk_id_empresa = ?",
            productoId, empresaId);
        if (filas.isEmpty()) {
            bot.enviarMensaje(v.getChatId(), "Ese producto no pertenece a tu negocio activo.",
                TelegramTeclado.soloMenu());
            return;
        }
        if (!estadoActivo(filas.get(0))) {
            bot.enviarMensaje(v.getChatId(), "Ese producto ya no está activo.",
                TelegramTeclado.soloMenu());
            return;
        }
        v.setContexto(CTX_AJUSTE + productoId);
        vinculacionRepository.save(v);
        String nombre = TelegramFlujoSupport.nombreConSku(
            String.valueOf(filas.get(0).get("nombre_producto")),
            TelegramFlujoSupport.skuTexto(filas.get(0).get("sku")));
        bot.enviarMensaje(v.getChatId(),
            "¿Cuántas unidades de *" + datosQuery.esc(nombre)
                + "* tenés realmente? (el sistema dice " + filas.get(0).get("stock_actual")
                + ")\n\nEscribí solo el número, o /cancelar para salir.",
            TelegramTeclado.cancelarYMenu("chk:x"));
    }

    public void procesarAjusteCantidad(TelegramVinculacion v, String texto) {
        Long productoId = productoDelContexto(v.getContexto());
        Long empresaId = productoId == null ? null : empresaContext.empresaValidada(v);
        if (productoId != null && empresaId == null) return;
        boolean permitido = productoId != null && puedeAjustarStock(v, empresaId);

        int cantidad = 0;
        if (permitido) {
            String limpio = texto == null ? "" : texto.trim();
            long valor;
            try {
                valor = Integer.parseInt(limpio);
            } catch (NumberFormatException e) {
                Long conMiles = cantidadConMiles(limpio);
                if (conMiles == null) {
                    bot.enviarMensaje(v.getChatId(),
                        "Esperaba un número (ej: 4). Escribilo de nuevo o /cancelar para salir.",
                        TelegramTeclado.cancelarYMenu("chk:x"));
                    return;
                }
                valor = conMiles;
            }
            if (valor < 0 || valor > 1_000_000) {
                bot.enviarMensaje(v.getChatId(), "La cantidad debe estar entre 0 y 1 000 000.",
                    TelegramTeclado.cancelarYMenu("chk:x"));
                return;
            }
            cantidad = (int) valor;
        }

        List<Map<String, Object>> filas = permitido
            ? jdbc.queryForList(
                "SELECT nombre_producto, fk_id_estado FROM hot_click_producto_tb WHERE id_producto = ? AND fk_id_empresa = ?",
                productoId, empresaId)
            : List.of();
        boolean activo = !filas.isEmpty() && estadoActivo(filas.get(0));
        if (!permitido || !activo) {
            v.setContexto(null);
            vinculacionRepository.save(v);
            bot.enviarMensaje(v.getChatId(),
                !permitido || filas.isEmpty() ? "No se pudo aplicar el ajuste." : "Ese producto ya no está activo.",
                TelegramTeclado.soloMenu());
            return;
        }

        try {
            stockService.ajustarAExistencia(productoId, cantidad, "telegram-chequeo", v.getUsuario().getCorreo());
            v.setContexto(null);
            vinculacionRepository.save(v);
            bot.enviarMensaje(v.getChatId(),
                "Listo ✅ *" + datosQuery.esc(String.valueOf(filas.get(0).get("nombre_producto")))
                    + "* ahora tiene *" + cantidad + "* unidades registradas.",
                tecladoTrasAjuste());
        } catch (Exception e) {
            log.error("[telegram-bot] fallo ajuste producto {} — {}", productoId, e.getClass().getSimpleName());
            bot.enviarMensaje(v.getChatId(), "No pude aplicar el ajuste. Intentá de nuevo en unos minutos.",
                TelegramTeclado.soloMenu());
        }
    }

    /** true si no puede ajustar (y ya se le avisó). */
    private boolean denegarAjuste(TelegramVinculacion v, Long empresaId) {
        if (puedeAjustarStock(v, empresaId)) return false;
        bot.enviarMensaje(v.getChatId(),
            flujoSupport.oculta(v.getUsuario(), empresaId, Dato.EXISTENCIAS)
                ? TelegramFlujoSupport.SIN_PERMISO_EXISTENCIAS
                : "Solo el propietario o un administrador del negocio puede ajustar el inventario.",
            TelegramTeclado.soloMenu());
        return true;
    }

    public boolean puedeAjustarStock(TelegramVinculacion v, Long empresaId) {
        if (flujoSupport.oculta(v.getUsuario(), empresaId, Dato.EXISTENCIAS)) return false;
        return miembroEmpresaRepository
            .findByUsuarioIdAndEmpresaIdAndEstado(v.getUsuario().getId(), empresaId, 1)
            .map(m -> "PROPIETARIO".equals(m.getRolEnEmpresa()) || "ADMIN".equals(m.getRolEnEmpresa()))
            .orElse(false);
    }

    private static List<List<Map<String, Object>>> tecladoTrasAjuste() {
        return TelegramTeclado.conMenu(List.of(
            List.of(TelegramClienteBotService.boton("✏️ Modificar otro", "inv:mod"))));
    }

    private static boolean estadoActivo(Map<String, Object> fila) {
        Object estado = fila.get("fk_id_estado");
        return estado instanceof Number n && n.intValue() == 1;
    }

    /** «1.000» y «1 000» con grupos exactos de tres cifras → valor; null si no cumple. */
    private static Long cantidadConMiles(String texto) {
        if (texto == null || !texto.matches("\\d{1,3}([. ]\\d{3})+")) return null;
        try {
            return Long.parseLong(texto.replaceAll("[. ]", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Id del producto guardado en el contexto, o null si está dañado. */
    private static Long productoDelContexto(String contexto) {
        if (contexto == null || !contexto.startsWith(CTX_AJUSTE)) return null;
        try {
            return Long.parseLong(contexto.substring(CTX_AJUSTE.length()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String etiquetaProducto(Map<String, Object> p) {
        String nombre = TelegramFlujoSupport.etiquetaConSku(
            String.valueOf(p.get("nombre_producto")),
            TelegramFlujoSupport.skuTexto(p.get("sku")), 24);
        return nombre + " · x" + p.get("stock_actual");
    }
}
