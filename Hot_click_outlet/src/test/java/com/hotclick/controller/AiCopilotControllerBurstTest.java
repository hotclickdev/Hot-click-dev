package com.hotclick.controller;

import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Usuario;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.RateLimiter;
import com.hotclick.security.TenantContext;
import com.hotclick.service.AiCopilotService;
import com.hotclick.service.AiQuotaService;
import com.hotclick.service.TextModerationService;
import com.hotclick.service.copilot.AiCopilotRolResolver;
import com.hotclick.service.copilot.AiCopilotStreamProcessor;
import com.hotclick.service.telegram.TelegramFlujoSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tope de ráfaga del copilot web FAIL-CLOSED: si la BD del rate limiter no responde,
 * {@code tryAcquireEstricto} niega el turno y el stream de IA nunca se lanza.
 */
@DisplayName("Copilot web: burst limit fail-closed con tryAcquireEstricto")
class AiCopilotControllerBurstTest {

    private static final long EMPRESA = 7L;
    private static final String CORREO = "usuario@test.invalid";

    private final AiCopilotService copilot = mock(AiCopilotService.class);
    private final RateLimiter limiter = mock(RateLimiter.class);
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final MiembroEmpresaRepository miembros = mock(MiembroEmpresaRepository.class);
    private final Executor mismoHilo = Runnable::run;
    private MockMvc chatMvc;

    @BeforeEach
    void setUp() {
        TelegramFlujoSupport soporte = new TelegramFlujoSupport();
        ReflectionTestUtils.setField(soporte, "miembroEmpresaRepository", miembros);
        AiCopilotRolResolver resolver = new AiCopilotRolResolver();
        ReflectionTestUtils.setField(resolver, "usuarioRepository", usuarios);
        ReflectionTestUtils.setField(resolver, "flujoSupport", soporte);

        TextModerationService moderacion = mock(TextModerationService.class);
        when(moderacion.moderar(any(String[].class))).thenReturn(new TextModerationService.ModerationResult(true, null));

        AiCopilotController chat = new AiCopilotController();
        ReflectionTestUtils.setField(chat, "aiCopilotService", copilot);
        ReflectionTestUtils.setField(chat, "aiQuotaService", mock(AiQuotaService.class));
        ReflectionTestUtils.setField(chat, "rateLimiter", limiter);
        ReflectionTestUtils.setField(chat, "sseExecutor", mismoHilo);
        ReflectionTestUtils.setField(chat, "textModerationService", moderacion);
        ReflectionTestUtils.setField(chat, "streamProcessor", mock(AiCopilotStreamProcessor.class));
        ReflectionTestUtils.setField(chat, "rolResolver", resolver);
        chatMvc = MockMvcBuilders.standaloneSetup(chat).build();

        TenantContext.set(EMPRESA);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(CORREO, "n/a", List.of()));
    }

    @AfterEach
    void limpiar() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    private void membershipDisponible() {
        Usuario u = new Usuario();
        u.setId(5L);
        Empresa e = new Empresa();
        e.setId(EMPRESA);
        u.setEmpresa(e);
        when(usuarios.findByCorreo(CORREO)).thenReturn(Optional.of(u));
        MiembroEmpresa m = new MiembroEmpresa();
        m.setRolEnEmpresa("PROPIETARIO");
        when(miembros.findByUsuarioIdAndEmpresaIdAndEstado(5L, EMPRESA, 1)).thenReturn(Optional.of(m));
        when(miembros.findByUsuarioIdAndEmpresaId(5L, EMPRESA)).thenReturn(Optional.of(m));
    }

    @Test
    @DisplayName("tryAcquireEstricto=false (BD caída) → no se invoca chatStream")
    void burstFailClosed() throws Exception {
        membershipDisponible();
        when(limiter.tryAcquireEstricto(anyString(), anyInt(), anyInt())).thenReturn(false);

        chatMvc.perform(post("/api/admin/ai/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"¿cuánto vendí?\"}"))
            .andExpect(status().isOk());

        verify(limiter).tryAcquireEstricto(eq("empresa:" + EMPRESA + ":ai:burst"), anyInt(), anyInt());
        verify(copilot, never()).chatStream(any(), anyString(), any(SseEmitter.class), anyBoolean(), anyLong());
    }

    @Test
    @DisplayName("tryAcquireEstricto=true → chatStream se lanza")
    void burstConTurno() throws Exception {
        membershipDisponible();
        when(limiter.tryAcquireEstricto(anyString(), anyInt(), anyInt())).thenReturn(true);

        chatMvc.perform(post("/api/admin/ai/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"¿cuánto vendí?\"}"))
            .andExpect(status().isOk());

        verify(copilot).chatStream(eq(EMPRESA), anyString(), any(SseEmitter.class), anyBoolean(), anyLong());
    }
}
