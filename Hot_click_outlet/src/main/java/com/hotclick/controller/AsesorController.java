package com.hotclick.controller;

import com.hotclick.dto.AiChatRequest;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.security.PermiteLector;
import com.hotclick.security.RateLimiter;
import com.hotclick.security.TenantContext;
import com.hotclick.service.AiQuotaService;
import com.hotclick.service.TextModerationService;
import com.hotclick.service.copilot.AsesorAcceso;
import com.hotclick.service.copilot.AsesorAccesoResolver;
import com.hotclick.service.copilot.AsesorFlag;
import com.hotclick.service.copilot.AsesorMensajes;
import com.hotclick.service.copilot.AsesorPantallas;
import com.hotclick.service.copilot.AsesorService;
import com.hotclick.service.copilot.AsesorSoporteService;
import com.hotclick.service.copilot.AiCopilotStreamProcessor;
import com.hotclick.sse.SseStreamHeaders;
import io.sentry.Sentry;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;

/**
 * Asesor de cada negocio (Fase 0: consulta y guía). Ruta propia, distinta de {@code /api/admin/ai/**} (solo dueño):
 * aquí el rol de equipo decide qué ve cada quien ({@link AsesorAccesoResolver}). Apagado por defecto
 * ({@code hotclick.asesor.habilitado}): responde 404. {@code @PermiteLector}: el lector puede preguntar, y nada de
 * lo que hace el Asesor escribe datos del negocio.
 */
@RestController
@PermiteLector
@RequestMapping("/api/negocio/asesor")
@PreAuthorize("hasAnyRole('EMPRENDEDOR','ADMIN')")
public class AsesorController {

    private static final Logger log = LoggerFactory.getLogger(AsesorController.class);
    private static final int BURST_MAX = 10;
    private static final int BURST_WINDOW = 300;
    private static final int MAX_MSG_CHARS = 2_000;

    public record SoporteRequest(
        @NotBlank @Size(max = 100) String titulo,
        @NotBlank @Size(max = 2000) String resumen,
        @Size(max = 80) String pantalla,
        @Size(max = 30) String version) {}

    @Autowired private AsesorFlag flag;
    @Autowired private AsesorAccesoResolver accesoResolver;
    @Autowired private AsesorService asesorService;
    @Autowired private AsesorSoporteService soporteService;
    @Autowired private AiQuotaService aiQuotaService;
    @Autowired private RateLimiter rateLimiter;
    @Autowired private TextModerationService textModerationService;
    @Autowired private AiCopilotStreamProcessor streamProcessor;
    @Autowired @Qualifier("sseExecutor") private Executor sseExecutor;

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> chat(@RequestBody AiChatRequest body, HttpServletResponse response) {
        if (!flag.habilitado()) return ResponseEntity.notFound().build();
        Long empresaId = TenantContext.get();
        Optional<AsesorAcceso> acceso = accesoResolver.resolver(empresaId);
        if (acceso.isEmpty()) return ResponseEntity.status(403).build();
        SseStreamHeaders.aplicar(response);
        SseEmitter emitter = new SseEmitter(120_000L);
        String mensaje = body == null || body.getMessage() == null ? "" : body.getMessage().trim();
        if (mensaje.isBlank()) return error(emitter, "Escribí tu consulta para Hot.");
        if (mensaje.length() > MAX_MSG_CHARS) {
            return error(emitter, "Tu mensaje supera las " + MAX_MSG_CHARS + " letras. Acortalo e intentá de nuevo.");
        }
        if (!textModerationService.moderar(mensaje).safe()) {
            return error(emitter, "Mensaje rechazado: contenido no permitido en la plataforma");
        }
        if (!rateLimiter.tryAcquire("empresa:" + empresaId + ":asesor:burst", BURST_MAX, BURST_WINDOW)) {
            return error(emitter, AsesorMensajes.RAFAGA);
        }
        emitter.onTimeout(emitter::complete);
        AsesorAcceso a = acceso.get();
        sseExecutor.execute(() -> {
            try {
                asesorService.chat(a, mensaje, emitter);
            } catch (Exception e) {
                log.error("[ASESOR] stream falló empresaId={}", empresaId, e);
                Sentry.captureException(e);
                streamProcessor.sendError(emitter, AsesorMensajes.IA_CAIDA);
            }
        });
        return ResponseEntity.ok(emitter);
    }

    /** Rol, capacidades, pantallas que puede abrir y uso del mes; para que el cliente arme chips y botones. */
    @GetMapping("/acceso")
    public ResponseEntity<?> acceso() {
        if (!flag.habilitado()) return ResponseEntity.notFound().build();
        Long empresaId = TenantContext.get();
        Optional<AsesorAcceso> acceso = accesoResolver.resolver(empresaId);
        if (acceso.isEmpty()) return ResponseEntity.status(403).body(ResponseDTO.error(AsesorMensajes.SIN_PERMISO));
        AsesorAcceso a = acceso.get();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rol", a.rol());
        m.put("capacidades", a.capacidades().stream().sorted().toList());
        m.put("pantallas", AsesorPantallas.clavesPara(a));
        m.put("uso", a.puede("panel") ? aiQuotaService.getUsoMes(empresaId) : null);
        return ResponseEntity.ok(m);
    }

    /** Texto exacto que se enviaría a soporte, ya enmascarado, con las partes ocultas para mostrarlas tachadas. */
    @PostMapping("/soporte/vista-previa")
    public ResponseEntity<?> vistaPrevia(@Valid @RequestBody SoporteRequest body) {
        if (!flag.habilitado()) return ResponseEntity.notFound().build();
        Optional<AsesorAcceso> acceso = accesoResolver.resolver(TenantContext.get());
        if (acceso.isEmpty()) return ResponseEntity.status(403).body(ResponseDTO.error(AsesorMensajes.SIN_PERMISO));
        return ResponseEntity.ok(soporteService.vistaPrevia(acceso.get(), body.titulo(), body.resumen(), body.pantalla(), body.version()));
    }

    /** Crea el ticket [ASESOR] solo con el texto que la persona aprobó (el cliente manda el final). */
    @PostMapping("/soporte/enviar")
    public ResponseEntity<?> enviar(@Valid @RequestBody SoporteRequest body) {
        if (!flag.habilitado()) return ResponseEntity.notFound().build();
        Optional<AsesorAcceso> acceso = accesoResolver.resolver(TenantContext.get());
        if (acceso.isEmpty()) return ResponseEntity.status(403).body(ResponseDTO.error(AsesorMensajes.SIN_PERMISO));
        AsesorSoporteService.Envio r = soporteService.enviar(acceso.get(), body.titulo(), body.resumen(), body.pantalla(), body.version());
        if (r.http() == 200) return ResponseEntity.ok(ResponseDTO.success(r.mensaje(), r.ticket()));
        return ResponseEntity.status(r.http()).body(ResponseDTO.error(r.mensaje()));
    }

    private ResponseEntity<SseEmitter> error(SseEmitter emitter, String msg) {
        sseExecutor.execute(() -> streamProcessor.sendError(emitter, msg));
        return ResponseEntity.ok(emitter);
    }
}
