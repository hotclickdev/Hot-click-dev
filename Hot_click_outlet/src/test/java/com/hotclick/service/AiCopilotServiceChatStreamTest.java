package com.hotclick.service;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.copilot.AiCopilotClaudeClient;
import com.hotclick.service.copilot.AiCopilotContextBuilder;
import com.hotclick.service.copilot.AiCopilotCrossSellService;
import com.hotclick.service.copilot.AiCopilotHistoryService;
import com.hotclick.service.copilot.AiCopilotMessageStore;
import com.hotclick.service.copilot.AiCopilotStreamProcessor;
import com.hotclick.service.copilot.AiCopilotSuggestionsService;
import com.hotclick.service.copilot.AiCopilotSyncChatService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("chatStream admin usa Claude sin tools de mutación")
class AiCopilotServiceChatStreamTest {

    @Mock AiQuotaService aiQuotaService;
    @Mock EmpresaRepository empresaRepository;
    @Mock AiCopilotContextBuilder contextBuilder;
    @Mock AiCopilotStreamProcessor streamProcessor;
    @Mock AiCopilotSuggestionsService suggestionsService;
    @Mock AiCopilotHistoryService historyService;
    @Mock AiCopilotMessageStore messageStore;
    @Mock AiCopilotSyncChatService syncChatService;
    @Mock AiCopilotCrossSellService crossSellService;
    @Spy com.hotclick.service.ai.FiltroSalidaIa filtroSalida = com.hotclick.service.ai.FiltroSalidaIa.porDefecto();

    @InjectMocks AiCopilotService service;

    @Test
    @DisplayName("Panel llama completarConClaude(..., puedeGestionar=false)")
    void chatStream_sinMutaciones() throws Exception {
        Empresa empresa = new Empresa();
        SseEmitter emitter = new SseEmitter();
        when(aiQuotaService.reservar(7L)).thenReturn(AiQuotaService.ResultadoReserva.OK);
        when(syncChatService.claudeDisponible()).thenReturn(true);
        when(empresaRepository.findById(7L)).thenReturn(Optional.of(empresa));
        when(syncChatService.completarConClaude(eq(7L), eq(empresa), eq("ventas de hoy"), isNull(), eq(false), eq(false), isNull()))
            .thenReturn(new AiCopilotClaudeClient.ResultadoLoopClaude("Hoy ₡50.000", 10, 20, null));
        when(streamProcessor.startHeartbeat(emitter)).thenReturn(() -> { });

        service.chatStream(7L, "ventas de hoy", emitter, false, null);

        verify(syncChatService).completarConClaude(7L, empresa, "ventas de hoy", null, false, false, null);
        verify(streamProcessor).streamText(emitter, "Hoy ₡50.000");
        verify(messageStore).saveMsg(empresa, null, "assistant", "Hoy ₡50.000", 20);
    }

    @Test
    @DisplayName("Panel: esDueno=true solo se propaga cuando el controller lo calculó (dueño); false para el resto")
    void chatStream_propagaEsDueno() throws Exception {
        Empresa empresa = new Empresa();
        SseEmitter emitter = new SseEmitter();
        when(aiQuotaService.reservar(7L)).thenReturn(AiQuotaService.ResultadoReserva.OK);
        when(syncChatService.claudeDisponible()).thenReturn(true);
        when(empresaRepository.findById(7L)).thenReturn(Optional.of(empresa));
        when(syncChatService.completarConClaude(eq(7L), eq(empresa), eq("ganancia"), isNull(), eq(false), eq(true), isNull()))
            .thenReturn(new AiCopilotClaudeClient.ResultadoLoopClaude("ok", 1, 2, null));
        when(streamProcessor.startHeartbeat(emitter)).thenReturn(() -> { });

        service.chatStream(7L, "ganancia", emitter, true, null);

        verify(syncChatService).completarConClaude(7L, empresa, "ganancia", null, false, true, null);
    }

    @Test
    @DisplayName("Sin empresaId no consulta Claude ni la BD")
    void chatStream_sinTenant_noNpe() {
        SseEmitter emitter = new SseEmitter();
        service.chatStream(null, "ventas de hoy", emitter, false, null);
        verify(streamProcessor).sendError(emitter, "Seleccioná un negocio para usar el copilot.");
        verify(empresaRepository, org.mockito.Mockito.never()).findById(org.mockito.ArgumentMatchers.any());
    }

    // ── H4: devolver la consulta cuando la IA no responde ────────────────────

    private void preparar(Empresa empresa, SseEmitter emitter) {
        when(aiQuotaService.reservar(7L)).thenReturn(AiQuotaService.ResultadoReserva.OK);
        when(syncChatService.claudeDisponible()).thenReturn(true);
        when(empresaRepository.findById(7L)).thenReturn(Optional.of(empresa));
        when(streamProcessor.startHeartbeat(emitter)).thenReturn(() -> { });
    }

    @Test
    @DisplayName("H4: la IA falla (loop null: 500/529/429/401/conexión) → se devuelve la consulta una vez y sube el error")
    void iaFalla_devuelveConsulta() throws Exception {
        Empresa empresa = new Empresa();
        SseEmitter emitter = new SseEmitter();
        preparar(empresa, emitter);
        when(syncChatService.completarConClaude(eq(7L), eq(empresa), eq("hola"), isNull(), eq(false), eq(false), isNull()))
            .thenReturn(null);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.chatStream(7L, "hola", emitter, false, null))
            .isInstanceOf(com.hotclick.exception.IntegracionExternaException.class);

        verify(aiQuotaService, org.mockito.Mockito.times(1)).devolverConsulta(7L);
        verify(streamProcessor, org.mockito.Mockito.never()).streamText(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("H4: conexión cortada (IOException) → se devuelve la consulta")
    void conexionCortada_devuelveConsulta() throws Exception {
        Empresa empresa = new Empresa();
        SseEmitter emitter = new SseEmitter();
        preparar(empresa, emitter);
        when(syncChatService.completarConClaude(eq(7L), eq(empresa), eq("hola"), isNull(), eq(false), eq(false), isNull()))
            .thenThrow(new java.io.IOException("connection reset"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.chatStream(7L, "hola", emitter, false, null))
            .isInstanceOf(com.hotclick.exception.IntegracionExternaException.class);

        verify(aiQuotaService, org.mockito.Mockito.times(1)).devolverConsulta(7L);
    }

    @Test
    @DisplayName("H4: respuesta sin texto y sin tokens cobrados → se devuelve")
    void respuestaVaciaSinTokens_devuelveConsulta() throws Exception {
        Empresa empresa = new Empresa();
        SseEmitter emitter = new SseEmitter();
        preparar(empresa, emitter);
        when(syncChatService.completarConClaude(eq(7L), eq(empresa), eq("hola"), isNull(), eq(false), eq(false), isNull()))
            .thenReturn(new AiCopilotClaudeClient.ResultadoLoopClaude("  ", 0, 0, null));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.chatStream(7L, "hola", emitter, false, null))
            .isInstanceOf(com.hotclick.exception.IntegracionExternaException.class);

        verify(aiQuotaService).devolverConsulta(7L);
    }

    @Test
    @DisplayName("B1: respuesta vacía pero con tokens ya cobrados → NO se devuelve y los tokens se registran")
    void respuestaVaciaConTokens_noSeDevuelve() throws Exception {
        Empresa empresa = new Empresa();
        SseEmitter emitter = new SseEmitter();
        preparar(empresa, emitter);
        when(syncChatService.completarConClaude(eq(7L), eq(empresa), eq("hola"), isNull(), eq(false), eq(false), isNull()))
            .thenReturn(new AiCopilotClaudeClient.ResultadoLoopClaude("  ", 5, 7, null));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.chatStream(7L, "hola", emitter, false, null))
            .isInstanceOf(com.hotclick.exception.IntegracionExternaException.class);

        verify(aiQuotaService, org.mockito.Mockito.never()).devolverConsulta(7L);
        verify(aiQuotaService).actualizarTokens(eq(7L), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("H4: respuesta entregada → NO se devuelve, aunque falle el guardado posterior")
    void respuestaEntregada_noSeDevuelve() throws Exception {
        Empresa empresa = new Empresa();
        SseEmitter emitter = new SseEmitter();
        preparar(empresa, emitter);
        when(syncChatService.completarConClaude(eq(7L), eq(empresa), eq("hola"), isNull(), eq(false), eq(false), isNull()))
            .thenReturn(new AiCopilotClaudeClient.ResultadoLoopClaude("Hola, listo", 5, 7, null));
        org.mockito.Mockito.lenient().doThrow(new IllegalStateException("bd"))
            .when(messageStore).saveMsg(eq(empresa), isNull(), eq("assistant"), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyInt());

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.chatStream(7L, "hola", emitter, false, null))
            .isInstanceOf(com.hotclick.exception.IntegracionExternaException.class);

        verify(streamProcessor).streamText(emitter, "Hola, listo");
        verify(aiQuotaService, org.mockito.Mockito.never()).devolverConsulta(org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    @DisplayName("H5/H7: sin consultas en el plan o tope diario → mensaje claro, sin llamar a la IA ni devolver nada")
    void reservaNegada_mensajeClaro() throws Exception {
        SseEmitter emitter = new SseEmitter();
        when(aiQuotaService.reservar(7L)).thenReturn(AiQuotaService.ResultadoReserva.SIN_PLAN);

        service.chatStream(7L, "hola", emitter, false, null);

        verify(streamProcessor).sendError(emitter, AiQuotaService.ResultadoReserva.SIN_PLAN.mensajeUsuario());
        verify(syncChatService, org.mockito.Mockito.never()).completarConClaude(
            org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.any());
        verify(aiQuotaService, org.mockito.Mockito.never()).devolverConsulta(org.mockito.ArgumentMatchers.anyLong());
    }
}
