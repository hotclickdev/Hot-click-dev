package com.hotclick.service;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import com.hotclick.dto.AccionPropuestaTelegram;
import com.hotclick.exception.IntegracionExternaException;
import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.security.TenantContext;
import com.hotclick.service.copilot.AiCopilotClaudeClient;
import com.hotclick.service.copilot.AiCopilotContextBuilder;
import com.hotclick.service.copilot.AiCopilotCrossSellService;
import com.hotclick.service.copilot.AiCopilotHistoryService;
import com.hotclick.service.copilot.AiCopilotMessageStore;
import com.hotclick.service.copilot.AiCopilotStreamProcessor;
import com.hotclick.service.copilot.AiCopilotSuggestionsService;
import com.hotclick.service.copilot.AiCopilotSyncChatService;
import com.hotclick.service.copilot.AiCopilotTextoRespuesta;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

/**
 * AI Copilot — Claude (Anthropic) en todos los canales:
 *   - chatStream (panel admin / resumen ejecutivo, SSE)
 *   - chatSync / crossSellCliente (bot de Telegram)
 *
 * NVIDIA NIM queda fuera de este flujo (el tier gratis falló en uso real).
 * TextModerationService sigue filtrando el mensaje en el controller.
 */
@Service
public class AiCopilotService {

    @Autowired private AiQuotaService               aiQuotaService;
    @Autowired private EmpresaRepository            empresaRepository;
    @Autowired private AiCopilotContextBuilder      contextBuilder;
    @Autowired private AiCopilotStreamProcessor     streamProcessor;
    @Autowired private AiCopilotSuggestionsService  suggestionsService;
    @Autowired private AiCopilotHistoryService      historyService;
    @Autowired private AiCopilotMessageStore        messageStore;
    @Autowired private AiCopilotSyncChatService     syncChatService;
    @Autowired private AiCopilotCrossSellService    crossSellService;
    @Autowired private com.hotclick.service.ai.FiltroSalidaIa filtroSalida;

    public boolean isEnabled() {
        return syncChatService.claudeDisponible();
    }

    public List<Map<String, Object>> getHistorial(Long empresaId, Long usuarioId, boolean esDueno) {
        return historyService.getHistorial(empresaId, usuarioId, esDueno);
    }

    public void limpiarHistorial(Long empresaId, Long usuarioId, boolean esDueno) {
        historyService.limpiarHistorial(empresaId, usuarioId, esDueno);
    }

    public List<Map<String, Object>> getProductosSinVentaAccionables(Long empresaId) {
        return contextBuilder.getProductosSinVentaAccionables(empresaId);
    }

    public Map<String, Object> getInsights(Long empresaId) {
        return contextBuilder.getInsights(empresaId);
    }

    public List<String> getSugerencias(Long empresaId) {
        return suggestionsService.getSugerencias(empresaId);
    }

    /** Panel admin y resumen ejecutivo: Claude + tools de consulta, respuesta por SSE. */
    @CircuitBreaker(name = "claude", fallbackMethod = "chatStreamFallback")
    public void chatStream(Long empresaId, String userMessage, SseEmitter emitter, boolean esDueno, Long usuarioId) {
        Long tenantId = TenantContext.get();
        if (empresaId == null) {
            streamProcessor.sendError(emitter, "Seleccioná un negocio para usar el copilot.");
            return;
        }

        AiQuotaService.ResultadoReserva reserva = aiQuotaService.reservar(empresaId);
        if (reserva != AiQuotaService.ResultadoReserva.OK) {
            streamProcessor.sendError(emitter, reserva.mensajeUsuario());
            return;
        }
        // Si la IA falla o no responde, la consulta se devuelve (una sola vez); si la respuesta sale, queda gastada.
        ReservaConsultaIa consulta = new ReservaConsultaIa(aiQuotaService, empresaId);

        Empresa empresa = empresaRepository.findById(empresaId).orElse(null);
        messageStore.saveMsg(empresa, usuarioId, "user", userMessage, 0);

        try (AutoCloseable ignored = streamProcessor.startHeartbeat(emitter)) {
            if (!isEnabled()) {
                streamProcessor.streamMock(emitter,
                    "*(modo desarrollo — configura ANTHROPIC_API_KEY para respuestas reales)*\n\n"
                        + "Hola, soy tu copilot de HOTCLICK. ¿En qué te puedo ayudar con tu negocio?");
                messageStore.saveMsg(empresa, usuarioId, "assistant", "Mock response", 0);
                return;
            }
            emitirRespuestaClaude(empresaId, empresa, userMessage, emitter, tenantId, esDueno, usuarioId, consulta);
        } catch (IntegracionExternaException e) {
            consulta.devolver();
            throw e;
        } catch (Exception e) {
            consulta.devolver();
            throw new IntegracionExternaException("claude-api",
                IntegracionExternaException.Tipo.DESCONOCIDO, tenantId,
                "Fallo en el stream del copilot", e);
        }
    }

    private void emitirRespuestaClaude(Long empresaId, Empresa empresa, String userMessage,
                                       SseEmitter emitter, Long tenantId, boolean esDueno,
                                       Long usuarioId, ReservaConsultaIa consulta) {
        try {
            // Panel web: sin tools de mutación (no hay botones de confirmar como en Telegram).
            // esDueno lo calcula el controller en el hilo del request (rol real, nunca del cliente).
            AiCopilotClaudeClient.ResultadoLoopClaude loop =
                syncChatService.completarConClaude(empresaId, empresa, userMessage, null, false, esDueno, usuarioId);
            if (loop == null || loop.texto() == null || loop.texto().isBlank()) {
                if (AiCopilotSyncChatService.cobrada(loop)) {
                    // Respondió vacío pero los tokens ya se pagaron: no se devuelve (B1 PR #949).
                    consulta.marcarEntregada();
                    aiQuotaService.actualizarTokens(empresaId, loop.uso());
                }
                throw new IntegracionExternaException("claude-api",
                    IntegracionExternaException.Tipo.IO_ERROR, tenantId,
                    "Claude no respondió", null);
            }
            // Mismo filtro de salida que Telegram (panel web).
            String texto = filtroSalida.filtrar(
                AiCopilotTextoRespuesta.normalizar(loop.texto(), AiCopilotTextoRespuesta.MAX_CHARS));
            streamProcessor.streamText(emitter, texto);
            consulta.marcarEntregada();
            messageStore.saveMsg(empresa, usuarioId, "assistant", texto, loop.tokensOut());
            aiQuotaService.actualizarTokens(empresaId, loop.uso());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IntegracionExternaException("claude-api",
                IntegracionExternaException.Tipo.TIMEOUT, tenantId,
                "Claude interrumpido", e);
        } catch (IntegracionExternaException e) {
            throw e;
        } catch (Exception e) {
            throw new IntegracionExternaException("claude-api",
                IntegracionExternaException.Tipo.DESCONOCIDO, tenantId,
                "Fallo llamando a Claude API", e);
        }
    }

    /** Variante síncrona (sin SSE) — hoy la usa el bot de Telegram. */
    public String chatSync(Long empresaId, String userMessage) {
        return syncChatService.chatSync(empresaId, userMessage);
    }

    public String chatSync(Long empresaId, String userMessage, String nombreUsuario) {
        return syncChatService.chatSync(empresaId, userMessage, nombreUsuario);
    }

    /**
     * Texto del modelo más, si aplica, una {@link AccionPropuestaTelegram} pendiente
     * de confirmación. Nunca viene ya ejecutada.
     */
    public record ChatConAccionesResultado(String texto, AccionPropuestaTelegram accionPropuesta) {}

    public ChatConAccionesResultado chatSyncConAcciones(Long empresaId, String userMessage,
                                                         String nombreUsuario, boolean puedeGestionar,
                                                         boolean esDueno, Long usuarioId) {
        return syncChatService.chatSyncConAcciones(empresaId, userMessage, nombreUsuario, puedeGestionar, esDueno, usuarioId);
    }

    public String crossSellCliente(Long empresaId, Long clienteId) {
        String texto = crossSellService.crossSellCliente(empresaId, clienteId);
        return texto == null ? null : filtroSalida.filtrar(texto);
    }

    /** Resilience4j exige el fallback en la misma clase que {@link #chatStream}. */
    @SuppressWarnings("unused")
    private void chatStreamFallback(Long empresaId, String userMessage, SseEmitter emitter, boolean esDueno, Long usuarioId, Throwable t) {
        streamProcessor.chatStreamFallback(empresaId, userMessage, emitter, t);
    }
}
