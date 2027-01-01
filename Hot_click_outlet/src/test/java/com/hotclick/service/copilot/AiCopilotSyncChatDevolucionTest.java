package com.hotclick.service.copilot;

import com.hotclick.model.AiMensaje;
import com.hotclick.model.Empresa;
import com.hotclick.repository.AiMensajeRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.AiCopilotService.ChatConAccionesResultado;
import com.hotclick.service.AiQuotaService;
import com.hotclick.service.TextModerationService;
import com.hotclick.service.ai.FiltroSalidaIa;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Telegram (chat síncrono): H3 (mismo historial reciente) y H4 (devolver la consulta si la IA no responde). Sin red. */
@DisplayName("Copiloto por Telegram: historial reciente y devolución de consulta")
class AiCopilotSyncChatDevolucionTest {

    private AiCopilotSyncChatService svc;
    private AiQuotaService cuota;
    private AiCopilotClaudeClient claude;
    private AiCopilotToolExecutor executor;
    private AiMensajeRepository mensajes;

    @BeforeEach
    void setUp() throws Exception {
        svc = new AiCopilotSyncChatService();
        cuota = mock(AiQuotaService.class);
        claude = mock(AiCopilotClaudeClient.class);
        executor = mock(AiCopilotToolExecutor.class);
        mensajes = mock(AiMensajeRepository.class);
        EmpresaRepository empresas = mock(EmpresaRepository.class);
        AiCopilotRequestBuilder requestBuilder = new AiCopilotRequestBuilder();
        ReflectionTestUtils.setField(requestBuilder, "aiMensajeRepository", mensajes);
        ReflectionTestUtils.setField(svc, "claudeApiKey", "clave-ficticia-de-test");
        ReflectionTestUtils.setField(svc, "aiQuotaService", cuota);
        ReflectionTestUtils.setField(svc, "empresaRepository", empresas);
        ReflectionTestUtils.setField(svc, "requestBuilder", requestBuilder);
        ReflectionTestUtils.setField(svc, "toolExecutor", executor);
        ReflectionTestUtils.setField(svc, "claudeClient", claude);
        ReflectionTestUtils.setField(svc, "messageStore", mock(AiCopilotMessageStore.class));
        ReflectionTestUtils.setField(svc, "filtroSalida", FiltroSalidaIa.porDefecto());
        ReflectionTestUtils.setField(svc, "textModerationService", new TextModerationService());
        when(cuota.reservar(1L)).thenReturn(AiQuotaService.ResultadoReserva.OK);
        when(empresas.findById(1L)).thenReturn(Optional.of(new Empresa()));
        when(executor.buildSystemPromptConTools(anyLong(), any(), any(), anyBoolean(), anyBoolean())).thenReturn("sys");
        when(executor.buildTools(anyLong(), anyBoolean(), anyBoolean())).thenReturn(List.of());
    }

    private static AiMensaje msg(String rol, String texto) {
        AiMensaje m = new AiMensaje();
        m.setRol(rol);
        m.setContenido(texto);
        // Del tramo que sí se reenvía al proveedor: desde el corte de privacidad del historial.
        ReflectionTestUtils.setField(m, "fechaCreacion", AiCopilotRequestBuilder.HISTORIAL_ENVIABLE_DESDE.plusSeconds(60));
        return m;
    }

    @Test
    @DisplayName("H4: el proveedor falla (null) → devuelve null para el fallback de Telegram y devuelve la consulta")
    void proveedorFalla() throws Exception {
        when(mensajes.recientesDelUsuario(eq(1L), eq(5L), anyBoolean(), any())).thenReturn(new ArrayList<>());
        when(claude.ejecutarLoopClaude(anyLong(), anyString(), any(), any(), anyBoolean())).thenReturn(null);

        assertThat(svc.chatSyncConAcciones(1L, "hola", "Ana", false, false, 5L)).isNull();

        verify(cuota).devolverConsulta(1L);
    }

    @Test
    @DisplayName("H4: excepción (conexión cortada) → null y se devuelve la consulta")
    void excepcion() throws Exception {
        when(mensajes.recientesDelUsuario(eq(1L), eq(5L), anyBoolean(), any())).thenReturn(new ArrayList<>());
        when(claude.ejecutarLoopClaude(anyLong(), anyString(), any(), any(), anyBoolean()))
            .thenThrow(new java.io.IOException("connection reset"));

        assertThat(svc.chatSyncConAcciones(1L, "hola", "Ana", false, false, 5L)).isNull();

        verify(cuota).devolverConsulta(1L);
    }

    @Test
    @DisplayName("B1: texto vacío sin tokens cobrados → se devuelve; vacío con tokens cobrados → NO se devuelve")
    void vacioSegunTokens() throws Exception {
        when(mensajes.recientesDelUsuario(eq(1L), eq(5L), anyBoolean(), any())).thenReturn(new ArrayList<>());
        when(claude.ejecutarLoopClaude(anyLong(), anyString(), any(), any(), anyBoolean()))
            .thenReturn(new AiCopilotClaudeClient.ResultadoLoopClaude(" ", 0, 0, null));
        assertThat(svc.chatSyncConAcciones(1L, "hola", "Ana", false, false, 5L)).isNull();
        verify(cuota).devolverConsulta(1L);

        org.mockito.Mockito.clearInvocations(cuota);
        when(cuota.reservar(1L)).thenReturn(AiQuotaService.ResultadoReserva.OK);
        when(claude.ejecutarLoopClaude(anyLong(), anyString(), any(), any(), anyBoolean()))
            .thenReturn(new AiCopilotClaudeClient.ResultadoLoopClaude(" ", 40, 12, null));
        assertThat(svc.chatSyncConAcciones(1L, "hola", "Ana", false, false, 5L)).isNull();
        verify(cuota, never()).devolverConsulta(anyLong());
    }

    @Test
    @DisplayName("H4: respuesta correcta → no se devuelve nada")
    void respuestaOk() throws Exception {
        when(mensajes.recientesDelUsuario(eq(1L), eq(5L), anyBoolean(), any())).thenReturn(new ArrayList<>());
        when(claude.ejecutarLoopClaude(anyLong(), anyString(), any(), any(), anyBoolean()))
            .thenReturn(new AiCopilotClaudeClient.ResultadoLoopClaude("Vendiste ₡10.000", 3, 4, null));

        ChatConAccionesResultado r = svc.chatSyncConAcciones(1L, "ventas", "Ana", false, false, 5L);

        assertThat(r.texto()).isEqualTo("Vendiste ₡10.000");
        verify(cuota, never()).devolverConsulta(anyLong());
    }

    @Test
    @DisplayName("H5: tope diario → mensaje claro por Telegram, sin llamar a la IA")
    void topeDiario() throws Exception {
        when(cuota.reservar(1L)).thenReturn(AiQuotaService.ResultadoReserva.TOPE_DIARIO);

        ChatConAccionesResultado r = svc.chatSyncConAcciones(1L, "ventas", "Ana", false, false, 5L);

        assertThat(r.texto()).contains("tope diario").contains("/menu");
        verify(claude, never()).ejecutarLoopClaude(anyLong(), anyString(), any(), any(), anyBoolean());
    }

    @Test
    @DisplayName("H3: Telegram arma el historial con los ÚLTIMOS mensajes y sin duplicar el recién guardado")
    void historialReciente() throws Exception {
        // nuevo → viejo: p3 (recién guardado), r2, p2, r1, p1
        when(mensajes.recientesDelUsuario(eq(1L), eq(5L), anyBoolean(), any())).thenReturn(new ArrayList<>(List.of(
            msg("user", "p3"), msg("assistant", "r2"), msg("user", "p2"), msg("assistant", "r1"), msg("user", "p1"))));
        when(claude.ejecutarLoopClaude(anyLong(), anyString(), any(), any(), anyBoolean()))
            .thenReturn(new AiCopilotClaudeClient.ResultadoLoopClaude("ok", 1, 1, null));

        svc.chatSyncConAcciones(1L, "p3", "Ana", false, false, 5L);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Map<String, Object>>> enviados = ArgumentCaptor.forClass(List.class);
        verify(claude).ejecutarLoopClaude(eq(1L), eq("sys"), enviados.capture(), any(), anyBoolean());
        assertThat(enviados.getValue()).extracting(m -> m.get("content"))
            .containsExactly("p1", "r1", "p2", "r2", "p3");
    }
}
