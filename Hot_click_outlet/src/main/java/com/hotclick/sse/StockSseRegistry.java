package com.hotclick.sse;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Registro thread-safe de conexiones SSE agrupadas por "empresaId:productoId".
 * La clave compuesta garantiza que un broadcast de un tenant nunca llegue a
 * una conexión registrada bajo otro tenant, aunque el productoId coincida.
 */
@Component
public class StockSseRegistry {

    private static final Logger log = LoggerFactory.getLogger(StockSseRegistry.class);

    public static final long SSE_TIMEOUT_MS = 10 * 60 * 1000L;
    public static final int MAX_TOTAL_CONNECTIONS = 500;
    public static final int MAX_CONNECTIONS_PER_PRODUCT = 50;

    private final ConcurrentHashMap<String, CopyOnWriteArraySet<SseEmitter>> registry =
        new ConcurrentHashMap<>();

    private final AtomicInteger activeConnections = new AtomicInteger(0);

    /*
     * Alta y baja van bajo este candado: el tope total, el tope por producto y el contador se
     * revisan y cambian juntos, y una baja no puede borrar un conjunto al que se está agregando.
     * Los envíos (broadcast y latido) no lo toman: recorren el conjunto copy-on-write, así un
     * cliente lento no frena las altas.
     */
    private final Object registerLock = new Object();

    public static class LimiteConexionesException extends RuntimeException {
        public static final int RETRY_AFTER_SEGUNDOS = 60;

        public LimiteConexionesException(String message) {
            super(message);
        }
    }

    public SseEmitter register(Long empresaId, Long productoId) {
        String key = key(empresaId, productoId);
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        AtomicBoolean closed = new AtomicBoolean(false);

        // Un mismo emisor puede avisar cierre, plazo y error: solo la primera vez descuenta.
        Runnable cleanup = () -> {
            if (!closed.compareAndSet(false, true)) return;
            synchronized (registerLock) {
                CopyOnWriteArraySet<SseEmitter> set = registry.get(key);
                if (set != null && set.remove(emitter)) {
                    activeConnections.decrementAndGet();
                    if (set.isEmpty()) registry.remove(key, set);
                }
            }
        };

        synchronized (registerLock) {
            if (activeConnections.get() >= MAX_TOTAL_CONNECTIONS) {
                throw new LimiteConexionesException("Demasiadas conexiones de aviso de stock");
            }
            CopyOnWriteArraySet<SseEmitter> set = registry.computeIfAbsent(key, k -> new CopyOnWriteArraySet<>());
            if (set.size() >= MAX_CONNECTIONS_PER_PRODUCT) {
                throw new LimiteConexionesException("Demasiadas conexiones para este producto");
            }
            set.add(emitter);
            activeConnections.incrementAndGet();
        }

        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());

        log.debug("SSE suscrito — key={} conexionesActivas={}", key, activeConnections.get());
        return emitter;
    }

    /** Suscriptores activos de una clave "empresaId:productoId" (vacío si no hay). */
    public Set<SseEmitter> suscriptores(Long empresaId, Long productoId) {
        Set<SseEmitter> set = registry.get(key(empresaId, productoId));
        return set != null ? set : Set.of();
    }

    public void broadcast(Long empresaId, Long productoId, Integer stockActual) {
        String key = key(empresaId, productoId);
        Set<SseEmitter> emitters = registry.get(key);
        if (emitters == null || emitters.isEmpty()) return;

        String payload = "{\"id_producto\":" + productoId + ",\"stock_actual\":" + stockActual + "}";

        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name("stock").data(payload));
            } catch (IOException | IllegalStateException ex) {
                emitter.completeWithError(ex);
            }
        }
        log.debug("SSE broadcast — key={} suscriptores={} stockActual={}", key, emitters.size(), stockActual);
    }

    /**
     * Comentario SSE cada 25s — evita que proxies cierren la conexión por inactividad.
     * Pendiente antes de tener varias instancias: las conexiones viven en la memoria de cada una,
     * pero el candado deja latir solo a una por turno y los avisos de stock no cruzan entre ellas.
     */
    @Scheduled(fixedDelay = 25_000)
    @SchedulerLock(name = "sse-heartbeat", lockAtMostFor = "PT20S", lockAtLeastFor = "PT10S")
    public void heartbeat() {
        if (registry.isEmpty()) return;
        registry.forEach((key, emitters) -> {
            for (SseEmitter emitter : emitters) {
                try {
                    emitter.send(SseEmitter.event().comment("heartbeat"));
                } catch (IOException | IllegalStateException ex) {
                    emitter.completeWithError(ex);
                }
            }
        });
    }

    private String key(Long empresaId, Long productoId) {
        return empresaId + ":" + productoId;
    }
}
