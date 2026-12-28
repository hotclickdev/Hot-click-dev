package com.hotclick.config;

import com.hotclick.security.TenantAwareTaskDecorator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ConcurrentTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Ejecutor async con TenantAwareTaskDecorator para propagar el tenant
 * a threads @Async. Pool acotado para no agotar conexiones de Supabase.
 *
 * maxPoolSize=5: con HikariCP en 3 conexiones, 5 threads async es suficiente
 * sin arriesgar pool exhaustion. Ajustar si se agregan más pods o se sube
 * el tier de Supabase.
 *
 * CallerRunsPolicy: si la cola está llena (100 tasks pendientes), el thread
 * del request principal ejecuta la tarea — backpressure natural.
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    @Bean(name = "taskExecutor")
    public Executor taskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(5);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("hotclick-async-");
        executor.setTaskDecorator(new TenantAwareTaskDecorator());
        executor.setRejectedExecutionHandler(new java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }

    /**
     * Executor dedicado al envío de correos (NotificacionEmailService y afines).
     * Un proveedor lento (SendGrid, SMTP) no debe frenar el resto de tareas @Async
     * que comparten taskExecutor. CallerRunsPolicy: si la cola (200) se llena, el
     * hilo llamador ejecuta el envío — los correos no se pierden.
     */
    @Bean(name = "correoExecutor")
    public Executor correoExecutor() {
        return nuevoThreadPoolTaskExecutor(4, 4, 200, "correo-");
    }

    private static Executor nuevoThreadPoolTaskExecutor(int core, int max, int cola, String prefijo) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(core);
        executor.setMaxPoolSize(max);
        executor.setQueueCapacity(cola);
        executor.setThreadNamePrefix(prefijo);
        executor.setTaskDecorator(new TenantAwareTaskDecorator());
        executor.setRejectedExecutionHandler(new java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }

    /**
     * Executor dedicado para streams SSE (AI copilot, executive, public chat).
     * CallerRunsPolicy aplica backpressure cuando el pool está lleno en lugar de
     * lanzar RejectedExecutionException.
     */
    /**
     * BAJO #477: executor propio del aviso de reembolso. Con la cola llena RECHAZA (AbortPolicy): el que encola
     * registra un warn y el barrido lo reintenta. Nunca corre el envío en el hilo del webhook (sin CallerRunsPolicy).
     */
    @Bean(name = "avisoReembolsoExecutor")
    public Executor avisoReembolsoExecutor(
            @org.springframework.beans.factory.annotation.Value("${hotclick.aviso-reembolso.cola:50}") int cola) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(cola);
        executor.setThreadNamePrefix("aviso-reembolso-");
        executor.setTaskDecorator(new TenantAwareTaskDecorator());
        executor.setRejectedExecutionHandler(new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }

    @Bean(name = "sseExecutor")
    public Executor sseExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(5);
        executor.setMaxPoolSize(20);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("hotclick-sse-");
        executor.setTaskDecorator(new TenantAwareTaskDecorator());
        executor.setRejectedExecutionHandler(new java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }

    /**
     * Executor para StockEventListener — un hilo virtual por evento de stock
     * o conexión SSE despachada, en vez de un pool acotado de platform threads.
     * Apto para esta carga porque cada tarea es de I/O corto (push a un emisor SSE)
     * y el volumen puede picar con clientes conectados simultáneamente; los hilos
     * virtuales no se bloquean reservando un platform thread mientras esperan I/O.
     *
     * ConcurrentTaskExecutor envuelve Executors.newVirtualThreadPerTaskExecutor()
     * para que Spring pueda aplicar TenantAwareTaskDecorator — sin esto, el
     * StockEventListener perdería el empresaId del TenantContext al saltar de thread.
     */
    @Bean(name = "stockEventExecutor")
    public Executor stockEventExecutor() {
        ConcurrentTaskExecutor executor = new ConcurrentTaskExecutor(Executors.newVirtualThreadPerTaskExecutor());
        executor.setTaskDecorator(new TenantAwareTaskDecorator());
        return executor;
    }

    /**
     * Llamadas en paralelo a los proveedores del filtro de imágenes (Claude y SafeSearch). Hilos virtuales:
     * son esperas de red. Pool propio para no competir con taskExecutor, donde corre el análisis en modo sombra
     * (si compartieran pool, la tarea padre podría esperar a sus hijas encoladas detrás de ella).
     */
    @Bean(name = "moderacionImagenExecutor")
    public Executor moderacionImagenExecutor() {
        ConcurrentTaskExecutor executor = new ConcurrentTaskExecutor(Executors.newVirtualThreadPerTaskExecutor());
        executor.setTaskDecorator(new TenantAwareTaskDecorator());
        return executor;
    }
}
