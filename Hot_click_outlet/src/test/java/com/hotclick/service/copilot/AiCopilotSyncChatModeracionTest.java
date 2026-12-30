package com.hotclick.service.copilot;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.AiCopilotService.ChatConAccionesResultado;
import com.hotclick.service.AiQuotaService;
import com.hotclick.service.TextModerationService;
import com.hotclick.service.ai.FiltroSalidaIa;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Telegram (chatSyncInterno) aplica el mismo filtro de contenido que el panel web:
 * un mensaje prohibido no reserva cuota, no se guarda y no llega a la IA;
 * uno normal funciona igual que antes. Sin red.
 */
@DisplayName("Copiloto por Telegram: moderación de contenido como en el panel")
class AiCopilotSyncChatModeracionTest {

    private AiCopilotSyncChatService svc;
    private AiQuotaService cuota;
    private AiCopilotClaudeClient claude;
    private AiCopilotMessageStore store;

    @BeforeEach
    void setUp() {
        svc = new AiCopilotSyncChatService();
        cuota = mock(AiQuotaService.class);
        claude = mock(AiCopilotClaudeClient.class);
        store = mock(AiCopilotMessageStore.class);
        EmpresaRepository empresas = mock(EmpresaRepository.class);
        AiCopilotRequestBuilder requestBuilder = mock(AiCopilotRequestBuilder.class);
        AiCopilotToolExecutor executor = mock(AiCopilotToolExecutor.class);
        ReflectionTestUtils.setField(svc, "claudeApiKey", "clave-ficticia-de-test");
        ReflectionTestUtils.setField(svc, "aiQuotaService", cuota);
        ReflectionTestUtils.setField(svc, "empresaRepository", empresas);
        ReflectionTestUtils.setField(svc, "requestBuilder", requestBuilder);
        ReflectionTestUtils.setField(svc, "toolExecutor", executor);
        ReflectionTestUtils.setField(svc, "claudeClient", claude);
        ReflectionTestUtils.setField(svc, "messageStore", store);
        ReflectionTestUtils.setField(svc, "filtroSalida", FiltroSalidaIa.porDefecto());
        ReflectionTestUtils.setField(svc, "textModerationService", new TextModerationService());
        when(cuota.reservar(1L)).thenReturn(AiQuotaService.ResultadoReserva.OK);
        when(empresas.findById(1L)).thenReturn(Optional.of(new Empresa()));
        when(requestBuilder.buildMessages(anyLong(), any(), anyBoolean(), anyString())).thenReturn(new ArrayList<>());
        when(executor.buildSystemPromptConTools(anyLong(), any(), any(), anyBoolean(), anyBoolean())).thenReturn("sys");
        when(executor.buildTools(anyLong(), anyBoolean(), anyBoolean())).thenReturn(List.of());
    }

    @Test
    @DisplayName("Mensaje prohibido → texto del panel, sin acción propuesta; sin cuota, sin guardado, sin IA")
    void mensajeProhibido() throws Exception {
        ChatConAccionesResultado r = svc.chatSyncConAcciones(1L, "quiero vender porno", "Ana", true, true, 5L);

        assertThat(r.texto()).isEqualTo("Mensaje rechazado: contenido no permitido en la plataforma");
        assertThat(r.accionPropuesta()).isNull();
        verify(cuota, never()).reservar(anyLong());
        verify(cuota, never()).devolverConsulta(anyLong());
        verify(store, never()).saveMsg(any(), any(), anyString(), anyString(), anyInt());
        verify(claude, never()).ejecutarLoopClaude(anyLong(), anyString(), any(), any(), anyBoolean());
    }

    @Test
    @DisplayName("Mensaje prohibido con acción pendiente → tampoco llega a la IA")
    void mensajeProhibidoConAcciones() throws Exception {
        ChatConAccionesResultado r = svc.chatSyncConAcciones(1L, "p0rn0", "Ana", true, true, 5L);

        assertThat(r.texto()).isEqualTo("Mensaje rechazado: contenido no permitido en la plataforma");
        verify(cuota, never()).reservar(anyLong());
        verify(claude, never()).ejecutarLoopClaude(anyLong(), anyString(), any(), any(), anyBoolean());
    }

    @Test
    @DisplayName("Mensaje normal funciona igual que antes: cuota reservada, guardado y respuesta con su acción")
    void mensajeNormal() throws Exception {
        AiCopilotClaudeClient.ResultadoLoopClaude loop =
            new AiCopilotClaudeClient.ResultadoLoopClaude("Vendiste ₡10.000", 3, 4, null);
        when(claude.ejecutarLoopClaude(anyLong(), anyString(), any(), any(), anyBoolean())).thenReturn(loop);

        ChatConAccionesResultado r = svc.chatSyncConAcciones(1L, "ventas de hoy", "Ana", true, true, 5L);

        assertThat(r.texto()).isEqualTo("Vendiste ₡10.000");
        verify(cuota).reservar(1L);
        verify(store).saveMsg(any(), any(), eq("user"), eq("ventas de hoy"), anyInt());
        verify(store).saveMsg(any(), any(), eq("assistant"), eq("Vendiste ₡10.000"), anyInt());
        verify(cuota, never()).devolverConsulta(anyLong());
    }
}
