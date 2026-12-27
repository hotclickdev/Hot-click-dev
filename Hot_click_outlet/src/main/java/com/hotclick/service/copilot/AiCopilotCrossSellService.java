package com.hotclick.service.copilot;

import com.hotclick.service.AiQuotaService;
import com.hotclick.service.ReservaConsultaIa;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Sugerencia de cross-sell para un cliente puntual (bot de Telegram).
 * Extraído bit-idéntico de AiCopilotService — no cambia comportamiento.
 */
@Service
public class AiCopilotCrossSellService {

    @Value("${anthropic.api-key:}")
    private String claudeApiKey;

    @Autowired private AiCopilotCrossSellContextLoader contextLoader;
    @Autowired private AiCopilotCrossSellClaudeCaller claudeCaller;
    @Autowired private AiQuotaService aiQuotaService;

    private boolean isClaudeEnabled() {
        return claudeApiKey != null && !claudeApiKey.isBlank();
    }

    /**
     * Sugerencia de cross-sell para un cliente puntual — la usa el flujo de
     * "Clientes" del bot de Telegram (TelegramFlujoService.sugerirCrossSellAsync)
     * para redactar 2-3 productos que ofrecerle según lo que ya compró.
     *
     * Es una llamada puntual, no una conversación: no consume el historial de
     * hot_click_ai_mensaje_tb ni escribe en él. Si el plan incluye consultas de IA,
     * gasta una del cupo de la empresa y respeta sus topes; si incluye 0, sigue
     * disponible sin cupo (así queda hasta que el dueño decida otra cosa).
     * Retorna {@code null} si la IA no está disponible, se agotó el cupo o no hay
     * suficiente historial/candidatos para sugerir — el caller cae a su propio
     * fallback SQL.
     */
    public String crossSellCliente(Long empresaId, Long clienteId) {
        if (!isClaudeEnabled()) return null;

        AiCopilotCrossSellContextLoader.CrossSellContext ctx = contextLoader.cargar(empresaId, clienteId);
        if (ctx == null) return null;

        String datosPrompt = contextLoader.armarDatosPrompt(ctx);
        AiQuotaService.ResultadoReserva reserva = aiQuotaService.reservar(empresaId);
        boolean reservada = reserva == AiQuotaService.ResultadoReserva.OK;
        // SIN_PLAN = el plan incluye 0 consultas: no hay cupo que gastar ni que devolver.
        if (!reservada && reserva != AiQuotaService.ResultadoReserva.SIN_PLAN) return null;
        ReservaConsultaIa consulta = new ReservaConsultaIa(aiQuotaService, empresaId);
        String sugerencia = claudeCaller.solicitarSugerencia(empresaId, clienteId, datosPrompt, consulta);
        // devolver() no hace nada si el proveedor sí contestó
        if (sugerencia == null && reservada) consulta.devolver();
        return sugerencia;
    }
}
