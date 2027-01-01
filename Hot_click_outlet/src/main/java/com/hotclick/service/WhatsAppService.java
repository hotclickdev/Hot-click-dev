package com.hotclick.service;

import com.hotclick.model.Pedido;
import com.hotclick.model.Usuario;
import com.hotclick.service.whatsapp.WaPlantilla;
import com.hotclick.service.whatsapp.WhatsAppHelpers;
import com.hotclick.service.whatsapp.WhatsAppMessageSender;
import com.hotclick.utils.Constants;
import com.hotclick.utils.FormatoColones;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Envía mensajes de WhatsApp via Meta Cloud API.
 * Si WHATSAPP_PHONE_ID o WHATSAPP_TOKEN no están configurados,
 * simula el envío (log en BD con estado SIMULADO) para poder
 * desarrollar y probar sin credenciales reales.
 *
 * Flujo: contexto del cliente → WaPlantilla aleatoria → Gemini personaliza → Meta API envía
 */
@Service
public class WhatsAppService {

    @Autowired private GeminiService geminiService;
    @Autowired private WhatsAppMessageSender messageSender;
    @Autowired private com.hotclick.repository.WaMensajeLogRepository waLogRepo;
    /** P8-02: tope de WhatsApp manuales del CRM por negocio por hora (además del límite por IP). */
    @org.springframework.beans.factory.annotation.Value("${hotclick.crm.whatsapp.max-por-hora-negocio:30}")
    private int maxCrmPorHoraNegocio = 30;

    // ── API pública ───────────────────────────────────────────────────────────

    @Async
    public void enviarConfirmacionPedido(Pedido pedido) {
        Usuario u = pedido.getUsuarioFinal();
        if (!puedeAvisarALaCuenta(pedido, u)) return;

        Map<String, String> ctx = new LinkedHashMap<>();
        ctx.put("nombre",       pedido.nombreComprador());
        ctx.put("numeroPedido", pedido.getNumeroPedido());
        ctx.put("total",        FormatoColones.miles(pedido.getTotalPedido()));
        ctx.put("productos",    WhatsAppHelpers.resumirProductos(pedido.getItems()));
        ctx.put("segmento",     WhatsAppHelpers.segmento(u));

        messageSender.enviar(u, pedido.getEmpresaId(), pedido.getNumeroPedido(),
               WaPlantilla.varianteAleatoria("CONFIRMACION_PEDIDO"), ctx);
    }

    @Async
    public void enviarGuiaAsignada(Pedido pedido) {
        Usuario u = pedido.getUsuarioFinal();
        if (!puedeAvisarALaCuenta(pedido, u)) return;

        Map<String, String> ctx = new LinkedHashMap<>();
        ctx.put("nombre",       pedido.nombreComprador());
        ctx.put("numeroPedido", pedido.getNumeroPedido());
        ctx.put("guia",         pedido.getNumeroGuia() != null ? pedido.getNumeroGuia() : "N/D");
        ctx.put("courier",      pedido.getUrlTracking() != null
                                && pedido.getUrlTracking().contains("correos") ? "Correos CR" : "HOTCLICK");

        messageSender.enviar(u, pedido.getEmpresaId(), pedido.getNumeroPedido(),
               WaPlantilla.varianteAleatoria("GUIA_ASIGNADA"), ctx);
    }

    @Async
    public void enviarSolicitudResena(Pedido pedido) {
        Usuario u = pedido.getUsuarioFinal();
        if (!puedeAvisarALaCuenta(pedido, u)) return;

        Map<String, String> ctx = new LinkedHashMap<>();
        ctx.put("nombre",    pedido.nombreComprador());
        ctx.put("productos", WhatsAppHelpers.resumirProductos(pedido.getItems()));
        ctx.put("puntos",    String.valueOf(u.getPuntosFidelidad()));
        ctx.put("segmento",  WhatsAppHelpers.segmento(u));

        messageSender.enviar(u, pedido.getEmpresaId(), pedido.getNumeroPedido(),
               WaPlantilla.varianteAleatoria("POST_ENTREGA_RESENA"), ctx);
    }

    /**
     * Los avisos de un pedido salen al teléfono de la cuenta. En una compra web sin sesión (lleva nombre escrito)
     * solo se envían si el teléfono escrito en el pedido es ese mismo.
     */
    private static boolean puedeAvisarALaCuenta(Pedido pedido, Usuario u) {
        if (u == null || u.getTelefono() == null) return false;
        boolean compraSinSesion = pedido.getClienteNombre() != null
            && com.hotclick.model.OrigenPedido.ONLINE.codigo().equals(pedido.getOrigen());
        return !compraSinSesion || WhatsAppHelpers.normalizarTelefono(u.getTelefono())
            .equals(WhatsAppHelpers.normalizarTelefono(pedido.getClienteTel()));
    }

    @Async
    public void enviarCarritoAbandonado(Usuario u, Long empresaId, String productos) {
        if (u == null || u.getTelefono() == null) return;

        Map<String, String> ctx = new LinkedHashMap<>();
        ctx.put("nombre",    u.getNombre());
        ctx.put("productos", productos);

        messageSender.enviar(u, empresaId, null,
               WaPlantilla.varianteAleatoria("CARRITO_ABANDONADO"), ctx);
    }

    @Async
    public void enviarReactivacion(Usuario u, Long empresaId, String ultimoProducto) {
        if (u == null || u.getTelefono() == null) return;

        long dias = u.getFechaUltimoAcceso() != null
            ? ChronoUnit.DAYS.between(
                u.getFechaUltimoAcceso().atZone(Constants.ZONA_CR),
                ZonedDateTime.now(Constants.ZONA_CR))
            : 60;

        Map<String, String> ctx = new LinkedHashMap<>();
        ctx.put("nombre",        u.getNombre());
        ctx.put("diasInactivo",  String.valueOf(dias));
        ctx.put("productos",     ultimoProducto != null ? ultimoProducto : "productos variados");
        ctx.put("puntos",        String.valueOf(u.getPuntosFidelidad()));
        ctx.put("segmento",      WhatsAppHelpers.segmento(u));

        messageSender.enviar(u, empresaId, null,
               WaPlantilla.varianteAleatoria("REACTIVACION"), ctx);
    }

    @Async
    public void enviarNuevoPedidoAEmprendedor(Pedido pedido) {
        if (pedido.getEmpresa() == null) return;
        String tel = pedido.getEmpresa().getNumeroWhatsapp() != null
            ? pedido.getEmpresa().getNumeroWhatsapp()
            : pedido.getEmpresa().getTelefonoEmpresa();
        if (tel == null || tel.isBlank()) return;

        Map<String, String> ctx = WhatsAppHelpers.contextoEmprendedor(pedido);
        messageSender.enviarANumero(tel, pedido.getEmpresaId(), pedido.getNumeroPedido(),
            WaPlantilla.varianteAleatoria("NUEVO_PEDIDO_EMPRENDEDOR"), ctx);
    }

    @Async
    public void enviarNuevoPedidoAAdminIT(Pedido pedido, String telefonoAdminIT) {
        if (telefonoAdminIT == null || telefonoAdminIT.isBlank()) return;

        Map<String, String> ctx = WhatsAppHelpers.contextoEmprendedor(pedido);
        String comprador = pedido.nombreComprador();
        ctx.put("nombreCliente", comprador != null ? comprador : "Invitado");

        messageSender.enviarANumero(telefonoAdminIT, pedido.getEmpresaId(), pedido.getNumeroPedido(),
            WaPlantilla.varianteAleatoria("NUEVO_PEDIDO_ADMIN"), ctx);
    }

    /** P8-02: escenarios que un negocio puede mandar a mano desde el CRM (sin plantillas de admin). */
    static final java.util.Set<String> ESCENARIOS_CRM =
        java.util.Set.of("REACTIVACION", "CARRITO_ABANDONADO", "POST_ENTREGA_RESENA");
    /** P8-02: claves de contexto que el negocio puede completar; nombre/segmento/puntos los pone el servidor. */
    static final java.util.Set<String> CTX_CRM = java.util.Set.of("diasInactivo", "productos");
    private static final int CTX_MAX = 300;
    private static final java.util.regex.Pattern URL = java.util.regex.Pattern.compile(
        "(?i)(https?://|www\\.|\\b[a-z0-9-]+\\.(com|net|org|io|co|cr|ly|me|app|link|xyz|info|site|online|shop|store)\\b)");

    /**
     * Envío manual desde el CRM: solo escenarios de {@link #ESCENARIOS_CRM} y claves de
     * {@link #CTX_CRM}, sin enlaces (P8-02). Devuelve el texto enviado para el timeline del CRM.
     */
    public String enviarDesdecrm(Usuario u, Long empresaId, String escenario,
                                  Map<String, String> ctxExtra) {
        if (u.getTelefono() == null) throw new IllegalStateException("El cliente no tiene teléfono registrado");
        Map<String, String> extra = validarCtxCrm(escenario, ctxExtra);
        exigirCupoNegocio(empresaId);

        Map<String, String> ctx = new LinkedHashMap<>(extra);
        ctx.put("nombre",   u.getNombre());
        ctx.put("segmento", WhatsAppHelpers.segmento(u));
        ctx.put("puntos",   String.valueOf(u.getPuntosFidelidad()));

        WaPlantilla plantilla = WaPlantilla.varianteAleatoria(escenario);
        return messageSender.enviar(u, empresaId, null, plantilla, ctx);
    }

    static Map<String, String> validarCtxCrm(String escenario, Map<String, ?> ctxExtra) {
        if (escenario == null || !ESCENARIOS_CRM.contains(escenario)) {
            throw new IllegalArgumentException("Escenario de WhatsApp no permitido");
        }
        Map<String, String> limpio = new LinkedHashMap<>();
        if (ctxExtra == null) return limpio;
        for (Map.Entry<String, ?> e : ctxExtra.entrySet()) {
            if (!CTX_CRM.contains(e.getKey())) {
                throw new IllegalArgumentException("Dato de mensaje no permitido: " + e.getKey());
            }
            if (!(e.getValue() instanceof String v)) {
                throw new IllegalArgumentException("Dato de mensaje inválido: " + e.getKey());
            }
            if (v.length() > CTX_MAX) throw new IllegalArgumentException("Dato de mensaje demasiado largo: " + e.getKey());
            if (URL.matcher(v).find()) throw new IllegalArgumentException("El mensaje no puede incluir enlaces");
            limpio.put(e.getKey(), v);
        }
        return limpio;
    }

    /** P8-02: límite por negocio. Cuenta los envíos de escenarios CRM de la última hora. */
    void exigirCupoNegocio(Long empresaId) {
        if (empresaId == null) return;
        long ultimaHora = waLogRepo.countByEmpresaTiposDesde(empresaId, ESCENARIOS_CRM,
            java.time.LocalDateTime.now(com.hotclick.utils.Constants.ZONA_CR).minusHours(1));
        if (ultimaHora >= maxCrmPorHoraNegocio) {
            throw new com.hotclick.exception.CrmWhatsAppLimiteException(
                "Llegaste al límite de " + maxCrmPorHoraNegocio + " mensajes de WhatsApp por hora. Probá más tarde.");
        }
    }
}
