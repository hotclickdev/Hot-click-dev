package com.hotclick.service.copilot;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.exception.IntegracionExternaException;
import com.hotclick.security.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class AiCopilotStreamProcessor {

    private static final Logger log = LoggerFactory.getLogger(AiCopilotStreamProcessor.class);
    private static final long PING_MS = 10_000;
    /** Candados por identidad de emitter: SseEmitter no es thread-safe entre heartbeat y respuesta. */
    private static final ConcurrentHashMap<SseEmitter, Candado> CANDADOS = new ConcurrentHashMap<>();
    /** Emisores ya finalizados (referencia débil): ignora envíos tardíos sin recrear entradas ni retener memoria. */
    private static final Map<SseEmitter, Boolean> CERRADOS = new WeakHashMap<>();

    private ObjectMapper objectMapper = new ObjectMapper();

    public AiCopilotStreamProcessor() {
    }

    @Autowired
    public AiCopilotStreamProcessor(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * Comentarios SSE periódicos para que Nginx no cierre el POST mientras Claude corre.
     */
    public AutoCloseable startHeartbeat(SseEmitter emitter) {
        registrarCierreContenedor(emitter);
        AtomicBoolean vivo = new AtomicBoolean(true);
        Thread hilo = new Thread(() -> latir(emitter, vivo), "copilot-sse-ping");
        hilo.setDaemon(true);
        hilo.start();
        return () -> {
            vivo.set(false);
            hilo.interrupt();
        };
    }

    private void latir(SseEmitter emitter, AtomicBoolean vivo) {
        while (vivo.get() && !estaCerrado(emitter)) {
            try {
                Thread.sleep(PING_MS);
                if (!vivo.get() || estaCerrado(emitter)) return;
                enviar(emitter, SseEmitter.event().name("ping").comment("ping").data("{}"));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (IOException | IllegalStateException e) {
                log.debug("[AI] heartbeat SSE cortado: {}", e.getMessage());
                return;
            }
        }
    }

    @SuppressWarnings("unused") // userMessage forma parte de la firma del fallback de Resilience4j
    public void chatStreamFallback(Long empresaId, String userMessage, SseEmitter emitter, Throwable t) {
        Long tenantId = TenantContext.get();
        IntegracionExternaException integrationEx = new IntegracionExternaException(
            "claude-api", IntegracionExternaException.Tipo.RATE_LIMIT, tenantId,
            "Circuit breaker abierto para Claude API", t);
        log.error("[claude-circuit] OPEN empresaId={} tenantId={} msg={}",
            empresaId, tenantId, integrationEx.getMessage(), integrationEx);
        sendError(emitter, "El asistente AI no está disponible temporalmente. Intente en unos minutos.");
    }

    public void streamText(SseEmitter emitter, String text) {
        try {
            if (text != null && !text.isBlank()) {
                enviar(emitter, SseEmitter.event().name("delta")
                    .data(objectMapper.writeValueAsString(Map.of("text", text))));
            }
            enviar(emitter, SseEmitter.event().name("done").data("{}"));
            cerrar(emitter);
        } catch (IOException | IllegalStateException e) {
            log.debug("[AI] cliente desconectado durante stream: {}", e.getMessage());
        }
    }

    public void streamMock(SseEmitter emitter, String text) {
        try {
            String[] words = text.split(" ");
            for (String w : words) {
                if (estaCerrado(emitter)) {
                    return;
                }
                enviar(emitter, SseEmitter.event().name("delta")
                    .data(objectMapper.writeValueAsString(Map.of("text", w + " "))));
                Thread.sleep(20);
            }
            enviar(emitter, SseEmitter.event().name("done").data("{}"));
            cerrar(emitter);
        } catch (IOException | IllegalStateException e) {
            log.debug("[AI] cliente desconectado durante mock stream: {}", e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            cerrar(emitter);
        }
    }

    /** Evento SSE con nombre propio (p. ej. «paso», «accion», «tema»). Si el cliente ya se fue, se ignora. */
    public void enviarEvento(SseEmitter emitter, String nombre, Map<String, Object> datos) {
        try {
            enviar(emitter, SseEmitter.event().name(nombre).data(objectMapper.writeValueAsString(datos)));
        } catch (IOException | IllegalStateException e) {
            log.debug("[AI] cliente desconectado, evento {} omitido: {}", nombre, e.getMessage());
        }
    }

    public void sendError(SseEmitter emitter, String msg) {
        try {
            enviar(emitter, SseEmitter.event().name("error")
                .data(objectMapper.writeValueAsString(Map.of("error", msg))));
            cerrar(emitter);
        } catch (IOException | IllegalStateException e) {
            log.debug("[AI] no se pudo enviar evento de error por SSE: {}", e.getMessage());
        }
    }

    int candadosActivos() {
        return CANDADOS.size();
    }

    /** SseEmitter no es thread-safe: heartbeat y respuesta no pueden intercalarse. */
    static void enviar(SseEmitter emitter, SseEmitter.SseEventBuilder event) throws IOException {
        if (emitter == null) {
            return;
        }
        Candado candado = adquirirCandado(emitter);
        if (candado == null) {
            return;
        }
        synchronized (candado) {
            if (candado.cerrado) {
                return;
            }
            asegurarCallbacks(emitter, candado);
            if (candado.cerrado) {
                return;
            }
            try {
                emitter.send(event);
            } catch (IOException | RuntimeException e) {
                descartarCandado(emitter, candado);
                throw e;
            }
        }
    }

    static void cerrar(SseEmitter emitter) {
        if (emitter == null) {
            return;
        }
        Candado candado = adquirirCandado(emitter);
        if (candado == null) {
            return;
        }
        synchronized (candado) {
            if (candado.cerrado) {
                return;
            }
            try {
                emitter.complete();
            } catch (RuntimeException e) {
                log.debug("[AI] cierre SSE ya finalizado: {}", e.getMessage());
            } finally {
                descartarCandado(emitter, candado);
            }
        }
    }

    private static void liberar(SseEmitter emitter) {
        if (emitter == null) {
            return;
        }
        Candado existente = CANDADOS.compute(emitter, (em, actual) -> {
            if (actual == null) {
                synchronized (CERRADOS) {
                    CERRADOS.put(em, Boolean.TRUE);
                }
                return null;
            }
            return actual;
        });
        if (existente == null) {
            return;
        }
        synchronized (existente) {
            if (existente.cerrado) {
                return;
            }
            descartarCandado(emitter, existente);
        }
    }

    private static Candado adquirirCandado(SseEmitter emitter) {
        return CANDADOS.compute(emitter, (em, actual) -> {
            if (actual != null) {
                return actual;
            }
            synchronized (CERRADOS) {
                if (CERRADOS.containsKey(em)) {
                    return null;
                }
            }
            return new Candado();
        });
    }

    private static void descartarCandado(SseEmitter emitter, Candado candado) {
        candado.cerrado = true;
        CANDADOS.compute(emitter, (em, actual) -> {
            synchronized (CERRADOS) {
                CERRADOS.put(em, Boolean.TRUE);
            }
            return actual == candado ? null : actual;
        });
    }

    private static boolean estaCerrado(SseEmitter emitter) {
        if (emitter == null) {
            return true;
        }
        synchronized (CERRADOS) {
            return CERRADOS.containsKey(emitter);
        }
    }

    private static void asegurarCallbacks(SseEmitter emitter, Candado candado) {
        if (!candado.callbacksRegistrados) {
            candado.callbacksRegistrados = true;
            registrarCierreContenedor(emitter);
        }
    }

    private static void registrarCierreContenedor(SseEmitter emitter) {
        if (emitter == null) {
            return;
        }
        emitter.onCompletion(() -> liberar(emitter));
        emitter.onTimeout(() -> cerrar(emitter));
        emitter.onError(e -> liberar(emitter));
    }

    private static final class Candado {
        boolean callbacksRegistrados;
        boolean cerrado;
    }
}
