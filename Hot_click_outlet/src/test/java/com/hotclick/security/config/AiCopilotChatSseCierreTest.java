package com.hotclick.security.config;

import com.hotclick.controller.AiCopilotController;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.security.RateLimiter;
import com.hotclick.security.TenantContext;
import com.hotclick.service.AiCopilotService;
import com.hotclick.service.AiQuotaService;
import com.hotclick.service.TextModerationService;
import com.hotclick.service.copilot.AiCopilotRolResolver;
import com.hotclick.service.copilot.AiCopilotStreamProcessor;
import com.hotclick.utils.Constants;
import jakarta.servlet.FilterChain;
import jakarta.servlet.Filter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * QA copiloto, hallazgos 2 y 8. Reglas de seguridad REALES ({@code SecurityAuthorizationRules}) + {@link AiCopilotController}
 * real + {@link AiCopilotStreamProcessor} real; solo el servicio de IA es un mock (nunca la API real).
 *
 * <p>Hallazgo 2: al cerrar el SSE el contenedor hace un despacho ASYNC; el filtro JWT no corre ahí, el contexto llega
 * anónimo y la regla de autorización lanzaba {@code AuthorizationDeniedException} (Chrome: ERR_INCOMPLETE_CHUNKED_ENCODING).
 * Aquí el filtro de autenticación de la prueba es un {@code OncePerRequestFilter} (como el JWT real: no corre en ASYNC)
 * y la sesión es STATELESS, igual que en producción.
 */
@SpringJUnitWebConfig(AiCopilotChatSseCierreTest.Contexto.class)
@DisplayName("Copiloto SSE: el stream cierra sin AuthorizationDeniedException (H2) y valida el mensaje sin 405 (H8)")
class AiCopilotChatSseCierreTest {

    /** Marca el despacho ASYNC que llegó (y si el contexto de seguridad venía vacío) para probar la causa real. */
    static final List<String> DESPACHOS = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * Puerta por petición: la respuesta mock no es thread-safe y el hilo SSE no puede escribir cabeceras
     * mientras el despacho inicial las escribe (ConcurrentModificationException en CI).
     */
    static final AtomicReference<CountDownLatch> PUERTA_SSE = new AtomicReference<>(new CountDownLatch(1));

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    static class Contexto {

        @Bean
        SecurityFilterChain cadena(HttpSecurity http) throws Exception {
            OncePerRequestFilter autenticacion = new OncePerRequestFilter() {
                @Override
                protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                        throws ServletException, IOException {
                    if (req.getHeader("X-Test-Sin-Sesion") == null) SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                        "dueno@prueba.test", "n/a", List.of(new SimpleGrantedAuthority("ROLE_" + Constants.ROL_EMPRENDEDOR))));
                    chain.doFilter(req, res);
                }
            };
            http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(SecurityAuthorizationRules.configure())
                .addFilterBefore(autenticacion, AuthorizationFilter.class)
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));
            return http.build();
        }

        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
        @Bean AiCopilotStreamProcessor streamProcessor() { return new AiCopilotStreamProcessor(); }

        @Bean(destroyMethod = "shutdownNow")
        ExecutorService sseExecutorServicio() { return Executors.newCachedThreadPool(); }

        @Bean("sseExecutor")
        Executor sseExecutor(ExecutorService servicio) {
            // La puerta se captura al entregar la tarea (hilo del request, antes del primer despacho).
            return tarea -> {
                CountDownLatch puerta = PUERTA_SSE.get();
                servicio.execute(() -> {
                    try {
                        puerta.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                    tarea.run();
                });
            };
        }

        @Bean AiCopilotController aiCopilotController() { return new AiCopilotController(); }
    }

    @Autowired private WebApplicationContext contexto;
    @MockitoBean private AiCopilotService aiCopilotService;
    @MockitoBean private AiQuotaService aiQuotaService;
    @MockitoBean private RateLimiter rateLimiter;
    @MockitoBean private TextModerationService moderacion;
    @MockitoBean private AiCopilotRolResolver rolResolver;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(contexto)
            .addFilters(contexto.getBean("springSecurityFilterChain", Filter.class))
            .build();
        TenantContext.set(11L);
        when(rateLimiter.tryAcquire(anyString(), anyInt(), anyInt())).thenReturn(true);
        when(moderacion.moderar(any(String[].class))).thenReturn(new TextModerationService.ModerationResult(true, null));
    }

    @AfterEach
    void limpiar() {
        TenantContext.clear();
        org.mockito.Mockito.reset(aiCopilotService, rateLimiter, moderacion);
    }

    private static String cuerpo(String mensaje) {
        return "{\"message\":" + new ObjectMapper().valueToTree(mensaje) + "}";
    }

    /** Hace el POST, espera a que el hilo SSE cierre el emitter y ejecuta el despacho ASYNC por la cadena real. */
    private MvcResult chatHastaElFinal(String mensaje) throws Exception {
        PUERTA_SSE.set(new CountDownLatch(1));
        try {
            MvcResult inicial = mockMvc.perform(post("/api/admin/ai/chat")
                    .contentType("application/json").accept("text/event-stream").content(cuerpo(mensaje)))
                .andExpect(request().asyncStarted())
                .andReturn();
            // El despacho inicial ya terminó de escribir cabeceras; recién ahora escribe el hilo SSE.
            PUERTA_SSE.get().countDown();
            // El contenido ya se escribió en la respuesta mock; esperar a que el hilo SSE termine y completar.
            long limite = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(10);
            while (!inicial.getRequest().isAsyncStarted() && System.currentTimeMillis() < limite) Thread.sleep(20);
            inicial.getAsyncResult(10_000);
            return mockMvc.perform(asyncDispatch(inicial)).andReturn();
        } finally {
            PUERTA_SSE.get().countDown();
        }
    }

    @Test
    @DisplayName("H2: el stream se lee hasta el final y el despacho ASYNC no lanza AuthorizationDeniedException")
    void streamCierraSinAuthorizationDenied() throws Exception {
        doAnswer(inv -> {
            SseEmitter emitter = inv.getArgument(2);
            contexto.getBean(AiCopilotStreamProcessor.class).streamText(emitter, "Vendiste ₡32.400 este mes.");
            return null;
        }).when(aiCopilotService).chatStream(eq(11L), eq("ventas del mes"), any(SseEmitter.class), anyBoolean(), any());

        MvcResult fin = chatHastaElFinal("ventas del mes");

        assertThat(fin.getResolvedException()).isNull();
        assertThat(fin.getResponse().getStatus()).isEqualTo(200);
        String cuerpo = fin.getResponse().getContentAsString();
        assertThat(cuerpo).contains("event:delta").contains("Vendiste").contains("event:done");
    }

    @Test
    @DisplayName("H8: mensaje vacío responde un evento SSE de error (no 405) y no llama a la IA")
    void mensajeVacioEventoDeError() throws Exception {
        MvcResult fin = chatHastaElFinal("   ");
        assertThat(fin.getResponse().getStatus()).isEqualTo(200);
        assertThat(fin.getResponse().getContentAsString()).contains("event:error").contains("Escribí tu consulta");
        verify(aiCopilotService, never()).chatStream(anyLong(), anyString(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("H8: mensaje de más de 2000 letras responde un evento SSE de error (no 405) y no llama a la IA")
    void mensajeLargoEventoDeError() throws Exception {
        MvcResult fin = chatHastaElFinal("a".repeat(2001));
        assertThat(fin.getResponse().getStatus()).isEqualTo(200);
        assertThat(fin.getResponse().getContentAsString()).contains("event:error").contains("2000");
        verify(aiCopilotService, never()).chatStream(anyLong(), anyString(), any(), anyBoolean(), any());
    }

    @Test
    @DisplayName("H2: la regla ASYNC no abre nada — sin sesión la petición original sigue siendo 401")
    void sinSesionSigueNegado() throws Exception {
        mockMvc.perform(post("/api/admin/ai/chat").header("X-Test-Sin-Sesion", "1")
                .contentType("application/json").accept("text/event-stream").content(cuerpo("hola")))
            .andExpect(status().isUnauthorized());
        verify(aiCopilotService, never()).chatStream(anyLong(), anyString(), any(), anyBoolean(), any());
    }
}
