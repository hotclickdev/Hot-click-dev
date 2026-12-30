package com.hotclick.service;

import java.util.Locale;
import com.fasterxml.jackson.databind.JsonNode;
import com.hotclick.service.telegram.TelegramDatosQueryService;
import com.hotclick.service.telegram.TelegramMenuBuilder;
import com.hotclick.service.telegram.TelegramUpdateRouter;
import com.hotclick.service.telegram.TelegramVinculacionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lógica del bot de Telegram para clientes (Emprendedor / PyME / Negocio Plus).
 *
 * Ruteo de cada update entrante:
 *   /start CODIGO       → vincula el chat con el usuario del panel
 *   botones (callbacks) → inventario, ventas de hoy, finanzas del mes, cambio de negocio
 *   texto libre         → AI Copilot (consume créditos de IA del plan)
 *   número + contexto   → ajuste de existencias del chequeo semanal
 *
 * Medidas de seguridad:
 *   - Solo chats privados; grupos y canales se ignoran.
 *   - Solo texto y botones — fotos, archivos, audios y stickers se rechazan.
 *   - Rate limit por chat: ráfaga por minuto + tope diario (RateLimiter en BD).
 *   - Toda consulta de datos va parametrizada y filtrada por la empresa activa,
 *     validando SIEMPRE que el usuario siga siendo miembro activo de esa empresa.
 *   - Ajustar stock exige rol PROPIETARIO o ADMIN en la empresa.
 */
@Service
public class TelegramBotUpdateService {

    private static final Logger log = LoggerFactory.getLogger(TelegramBotUpdateService.class);

    @Autowired private TelegramUpdateRouter        router;
    @Autowired private AiCopilotService            aiCopilotService;
    @Autowired private TelegramClienteBotService   bot;
    @Autowired private TelegramVinculacionService  vinculacionService;
    @Autowired private TelegramMenuBuilder         menuBuilder;
    @Autowired private TelegramDatosQueryService   datosQueryService;
    @Autowired private TelegramFlujoService        telegramFlujoService;
    @Autowired private com.hotclick.service.telegram.TelegramAbusoService abuso;
    @Autowired private com.hotclick.security.VisibilidadEmpleado visibilidadEmpleado;

    // ── Entrada única desde el webhook ────────────────────────────────────────

    @Transactional
    public void procesarUpdate(JsonNode update) {
        router.procesarUpdate(update);
    }

    /**
     * Responde un texto libre fuera del hilo del webhook. Si el proveedor de IA
     * está caído (chatSyncConAcciones → null), degrada a los datos estructurados
     * según la intención detectada — la conversación nunca queda sin respuesta.
     * Si el modelo propuso una mutación (solo posible cuando puedeGestionar=true),
     * la registra como borrador pendiente con botones Confirmar/Cancelar — nunca
     * la ejecuta acá.
     */
    @org.springframework.scheduling.annotation.Async
    public void responderConIa(Long chatId, Long empresaId, String texto, String nombreUsuario, boolean puedeGestionar,
                             boolean esDueno, Long usuarioId) {
        try {
            AiCopilotService.ChatConAccionesResultado resultado =
                aiCopilotService.chatSyncConAcciones(empresaId, texto, nombreUsuario, puedeGestionar, esDueno, usuarioId);
            if (resultado != null) {
                boolean hayAccionPendiente = resultado.accionPropuesta() != null;
                bot.enviarMensajeIa(chatId, resultado.texto(), hayAccionPendiente ? null : menuBuilder.tecladoRespuestaIa());
                if (hayAccionPendiente) {
                    vinculacionService.vinculacionActiva(chatId).ifPresent(v -> telegramFlujoService.proponerAccion(v, resultado.accionPropuesta()));
                }
                return;
            }

            String lower = texto.toLowerCase(Locale.ROOT);
            String datos = null;
            if (contieneAlguna(lower, "vend", "venta", "ingres", "cobr", "pedido")) {
                datos = datosQueryService.mensajeVentasHoy(empresaId);
            } else if (contieneAlguna(lower, "stock", "inventari", "producto", "agotad")) {
                boolean verExistencias = !visibilidadEmpleado.ocultosPara(empresaId, esDueno)
                    .contains(com.hotclick.security.VisibilidadEmpleado.Dato.EXISTENCIAS);
                datos = datosQueryService.mensajeInventario(empresaId, verExistencias);
            } else if (contieneAlguna(lower, "finanz", "gananc", "utilidad", "ticket")) {
                if (esDueno) {
                    datos = datosQueryService.mensajeFinanzasMes(empresaId);
                } else {
                    bot.enviarMensaje(chatId, "Las finanzas del negocio solo las puede consultar el dueño.");
                    vinculacionService.vinculacionActiva(chatId).ifPresent(menuBuilder::mostrarMenu);
                    return;
                }
            }

            if (datos != null) {
                bot.enviarMensaje(chatId, "La IA no está disponible en este momento — esto es lo que te puedo mostrar:\n\n" + datos, menuBuilder.tecladoRespuestaIa());
            } else {
                bot.enviarMensaje(chatId, "El asistente de IA no está disponible en este momento. Mientras tanto podés consultar tus datos con los botones:");
                vinculacionService.vinculacionActiva(chatId).ifPresent(menuBuilder::mostrarMenu);
            }
        } catch (Exception e) {
            log.error("[telegram-bot] fallo respondiendo texto libre en chat "
                + com.hotclick.service.telegram.TelegramTexto.chatEnmascarado(chatId), com.hotclick.service.telegram.TelegramTexto.paraLog(e));
            bot.enviarMensaje(chatId, "No pude procesar tu mensaje. Intentá de nuevo en unos minutos o escribí /menu.");
            abuso.avisarErrorDeUsuario(chatId, e);
        }
    }

    private boolean contieneAlguna(String texto, String... claves) {
        for (String clave : claves) {
            if (texto.contains(clave)) return true;
        }
        return false;
    }
}
