package com.hotclick.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.PublicChatRequest;
import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.security.ClientIpResolver;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.PublicChatService;
import com.hotclick.service.TextModerationService;
import com.hotclick.service.shoppingassistant.AsistenteCuotaDiaria;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.concurrent.Executor;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Fail-closed en el chat público: si {@link RateLimiter#tryAcquireEstricto} devuelve
 * false (tope superado o BD caída), visitante se corta con error y empresa degrada
 * a búsqueda sin IA.
 */
@DisplayName("Chat público — cuota estricta (fail-closed) por visitante y empresa")
class PublicChatControllerCuotaEstrictoTest {

    private static final long EMPRESA_ID = 7L;

    private PublicChatController controller;
    private PublicChatService chatService;
    private RateLimiter rateLimiter;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        controller = new PublicChatController();
        chatService = mock(PublicChatService.class);
        rateLimiter = mock(RateLimiter.class);

        EmpresaRepository empresas = mock(EmpresaRepository.class);
        Empresa empresa = new Empresa();
        empresa.setId(EMPRESA_ID);
        when(empresas.findBySlug("tienda")).thenReturn(Optional.of(empresa));

        TextModerationService moderacion = mock(TextModerationService.class);
        when(moderacion.moderar(any(String[].class)))
            .thenReturn(new TextModerationService.ModerationResult(true, null));

        ClientIpResolver ips = mock(ClientIpResolver.class);
        when(ips.resolve(any())).thenReturn("203.0.113.9");

        Executor directo = Runnable::run;
        ReflectionTestUtils.setField(controller, "chatService", chatService);
        ReflectionTestUtils.setField(controller, "empresaRepository", empresas);
        ReflectionTestUtils.setField(controller, "rateLimiter", rateLimiter);
        ReflectionTestUtils.setField(controller, "clientIpResolver", ips);
        ReflectionTestUtils.setField(controller, "sseExecutor", directo);
        ReflectionTestUtils.setField(controller, "textModerationService", moderacion);
        ReflectionTestUtils.setField(controller, "objectMapper", new ObjectMapper());
        ReflectionTestUtils.setField(controller, "maxDiarioVisitante", 60);
        ReflectionTestUtils.setField(controller, "maxDiarioEmpresa", 3000);
        ReflectionTestUtils.setField(controller, "maxDiarioGlobal", 5000);
        when(rateLimiter.tryAcquireEstricto(anyString(), anyInt(), anyInt())).thenReturn(true);
        AsistenteCuotaDiaria asistenteCuota = mock(AsistenteCuotaDiaria.class);
        when(asistenteCuota.reservar(any(), anyBoolean(), any())).thenReturn(AsistenteCuotaDiaria.Reserva.OK);
        ReflectionTestUtils.setField(controller, "asistenteCuota", asistenteCuota);
        request = new MockHttpServletRequest();
    }

    @Test
    @DisplayName("visitanteKey en false (tope o BD caída): error de límite y no se llama al chat")
    void visitanteFalse_cortaSinChat() {
        when(rateLimiter.tryAcquireEstricto(startsWith("public_chat:ip:"), eq(60), anyInt())).thenReturn(false);

        controller.chat("tienda", mensaje("una lampara"), request);

        verifyNoInteractions(chatService);
        verify(rateLimiter, never()).tryAcquireEstricto(startsWith("empresa:"), anyInt(), anyInt());
    }

    @Test
    @DisplayName("empresaKey en false (tope o BD caída): responde sin modelo (conModelo=false)")
    void empresaFalse_degradaSinModelo() {
        when(rateLimiter.tryAcquireEstricto(startsWith("public_chat:ip:"), anyInt(), anyInt())).thenReturn(true);
        when(rateLimiter.tryAcquireEstricto(startsWith("empresa:"), eq(3000), anyInt())).thenReturn(false);

        controller.chat("tienda", mensaje("una lampara"), request);

        verify(chatService).chat(eq(EMPRESA_ID), anyBoolean(), eq("una lampara"), anyInt(), any(), any(), any(), any(),
            eq(false), any());
    }

    private static PublicChatRequest mensaje(String texto) {
        PublicChatRequest body = new PublicChatRequest();
        body.setMessage(texto);
        return body;
    }
}
