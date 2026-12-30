package com.hotclick.service.copilot;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.AiQuotaService;
import com.hotclick.service.ReservaConsultaIa;
import com.hotclick.service.TextModerationService;
import com.hotclick.service.ai.FiltroSalidaIa;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

import static com.hotclick.service.AiCopilotService.ChatConAccionesResultado;

/**
 * Chat síncrono del Copilot (bot de Telegram) vía Claude.
 * Extraído bit-idéntico de AiCopilotService — no cambia comportamiento.
 */
@Service
public class AiCopilotSyncChatService {

    private static final Logger log = LoggerFactory.getLogger(AiCopilotSyncChatService.class);

    @Value("${anthropic.api-key:}")
    private String claudeApiKey;

    @Autowired private EmpresaRepository        empresaRepository;
    @Autowired private AiQuotaService           aiQuotaService;
    @Autowired private AiCopilotRequestBuilder  requestBuilder;
    @Autowired private AiCopilotToolExecutor    toolExecutor;
    @Autowired private AiCopilotClaudeClient    claudeClient;
    @Autowired private AiCopilotMessageStore    messageStore;
    @Autowired private FiltroSalidaIa           filtroSalida;
    @Autowired private TextModerationService    textModerationService;

    private boolean isClaudeEnabled() {
        return claudeApiKey != null && !claudeApiKey.isBlank();
    }

    public boolean claudeDisponible() {
        return isClaudeEnabled();
    }

    /**
     * Claude + tools. No reserva cuota ni persiste mensajes.
     * En el panel web usar {@code puedeGestionar=false}: las mutaciones
     * dependen de botones de confirmación de Telegram.
     */
    public AiCopilotClaudeClient.ResultadoLoopClaude completarConClaude(
            Long empresaId, Empresa empresa, String userMessage,
            String nombreUsuario, boolean puedeGestionar, boolean esDueno, Long usuarioId)
            throws java.io.IOException, InterruptedException {
        List<Map<String, Object>> messages = requestBuilder.buildMessages(empresaId, usuarioId, esDueno, userMessage);
        String systemPrompt = toolExecutor.buildSystemPromptConTools(
            empresaId, empresa, nombreUsuario, puedeGestionar, esDueno);
        List<Map<String, Object>> tools = toolExecutor.buildTools(empresaId, puedeGestionar, esDueno);
        return claudeClient.ejecutarLoopClaude(empresaId, systemPrompt, messages, tools, esDueno);
    }

    /**
     * Variante síncrona (sin SSE) para canales que necesitan la respuesta completa
     * en un solo string — hoy la usa el bot de Telegram.
     *
     * Reserva cuota igual que chatStream (verificarYReservar antes del call).
     * Retorna {@code null} cuando el PROVEEDOR de IA falló (timeout/HTTP error) —
     * el caller decide su propio fallback. Cuota agotada y modo-desarrollo sí
     * devuelven mensaje, porque son respuestas definitivas, no fallos transitorios.
     */
    public String chatSync(Long empresaId, String userMessage) {
        return chatSync(empresaId, userMessage, null);
    }

    /** Variante con el nombre del usuario que escribe (Telegram) para personalizar el saludo/tono. */
    public String chatSync(Long empresaId, String userMessage, String nombreUsuario) {
        ChatConAccionesResultado r = chatSyncInterno(empresaId, userMessage, nombreUsuario, false, false, null); // fail-closed: sin rol, sin finanzas
        return r != null ? r.texto() : null;
    }

    /**
     * Igual que {@link #chatSync}, pero cuando {@code puedeGestionar} es true expone
     * además herramientas de mutación (proponer_*) que el modelo puede usar para
     * proponer una acción — nunca para ejecutarla directamente (ver AccionPropuestaTelegram).
     */
    public ChatConAccionesResultado chatSyncConAcciones(Long empresaId, String userMessage,
                                                         String nombreUsuario, boolean puedeGestionar, boolean esDueno,
                                                         Long usuarioId) {
        return chatSyncInterno(empresaId, userMessage, nombreUsuario, puedeGestionar, esDueno, usuarioId);
    }

    private ChatConAccionesResultado chatSyncInterno(Long empresaId, String userMessage,
                                                       String nombreUsuario, boolean puedeGestionar, boolean esDueno,
                                                       Long usuarioId) {
        // Mismo filtro de contenido que el panel web: antes de reservar cuota y de guardar el mensaje.
        // No se loguea el texto rechazado. Sin acción propuesta; null solo significa «IA caída».
        if (!textModerationService.moderar(userMessage).safe()) {
            return new ChatConAccionesResultado("Mensaje rechazado: contenido no permitido en la plataforma", null);
        }

        AiQuotaService.ResultadoReserva reserva = aiQuotaService.reservar(empresaId);
        if (reserva != AiQuotaService.ResultadoReserva.OK) {
            return new ChatConAccionesResultado(
                reserva.mensajeUsuario() + " Podés seguir usando los botones del menú (/menu), que no consumen consultas.",
                null);
        }
        ReservaConsultaIa consulta = new ReservaConsultaIa(aiQuotaService, empresaId);

        Empresa empresa = empresaRepository.findById(empresaId).orElse(null);
        messageStore.saveMsg(empresa, usuarioId, "user", userMessage, 0);

        if (!isClaudeEnabled()) {
            String mock = "(modo desarrollo — configurá ANTHROPIC_API_KEY para respuestas reales)\n\nHola, soy tu copilot de HotClick. ¿En qué te ayudo con tu negocio?";
            messageStore.saveMsg(empresa, usuarioId, "assistant", mock, 0);
            return new ChatConAccionesResultado(mock, null);
        }

        try {
            AiCopilotClaudeClient.ResultadoLoopClaude loop =
                completarConClaude(empresaId, empresa, userMessage, nombreUsuario, puedeGestionar, esDueno, usuarioId);
            if (loop == null || loop.texto() == null || loop.texto().isBlank()) {
                if (loop != null && cobrada(loop)) {
                    // El modelo respondió (vacío) y la plataforma ya pagó los tokens: no se devuelve (B1 PR #949).
                    consulta.marcarEntregada();
                    aiQuotaService.actualizarTokens(empresaId, loop.uso());
                } else {
                    consulta.devolver(); // falla de transporte o nada cobrado: la consulta no se cuenta
                }
                return null;
            }

            // Filtro determinista antes de guardar y de mandar a Telegram: sin enlaces externos,
            // teléfonos, cuentas ni correos aunque un dato de terceros haya inyectado instrucciones.
            String texto = filtroSalida.filtrar(
                AiCopilotTextoRespuesta.normalizar(loop.texto(), AiCopilotTextoRespuesta.MAX_CHARS));
            consulta.marcarEntregada();
            messageStore.saveMsg(empresa, usuarioId, "assistant", texto, loop.tokensOut());
            aiQuotaService.actualizarTokens(empresaId, loop.uso());
            return new ChatConAccionesResultado(texto, loop.accionPropuesta());

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            consulta.devolver();
            return null;
        } catch (Exception e) {
            consulta.devolver();
            log.error("[AI-sync] empresaId={} fallo llamando a Claude — {}", empresaId, e.getMessage());
            return null;
        }
    }

    /**
     * true si el modelo respondió y la plataforma ya pagó tokens (usage con entrada o salida): esa consulta no se
     * devuelve aunque el texto venga vacío, para que un mensaje inyectado («respondé sin texto») no regale llamadas.
     */
    public static boolean cobrada(AiCopilotClaudeClient.ResultadoLoopClaude loop) {
        return loop != null && (loop.tokensIn() > 0 || loop.tokensOut() > 0);
    }
}
