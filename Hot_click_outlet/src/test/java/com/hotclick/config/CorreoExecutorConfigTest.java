package com.hotclick.config;

import com.hotclick.service.NotificacionEmailService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.lang.reflect.Method;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El executor de correos vive separado de taskExecutor: un proveedor de correo
 * lento no debe frenar las demás tareas @Async. Sin levantar Spring: se invoca
 * el método @Bean directamente y se revisa la config y los @Async de la clase.
 */
@DisplayName("correoExecutor: 4 hilos, cola 200, prefijo correo- y CallerRunsPolicy")
class CorreoExecutorConfigTest {

    private final AsyncConfig config = new AsyncConfig();

    @Test
    void beanConTamanosPrefijoYPolEsperados() throws Exception {
        ThreadPoolTaskExecutor executor = (ThreadPoolTaskExecutor) config.correoExecutor();
        ThreadPoolExecutor tpe = executor.getThreadPoolExecutor();

        assertThat(tpe.getCorePoolSize()).isEqualTo(4);
        assertThat(tpe.getMaximumPoolSize()).isEqualTo(4);
        assertThat(((LinkedBlockingQueue<?>) tpe.getQueue()).remainingCapacity()).isEqualTo(200);
        assertThat(executor.getThreadNamePrefix()).isEqualTo("correo-");
        assertThat(tpe.getRejectedExecutionHandler()).isInstanceOf(ThreadPoolExecutor.CallerRunsPolicy.class);
    }

    @Test
    void prefijoSeAplicaALosHilos() throws Exception {
        ThreadPoolTaskExecutor executor = (ThreadPoolTaskExecutor) config.correoExecutor();
        AtomicInteger aciertos = new AtomicInteger();
        for (int i = 0; i < 8; i++) {
            executor.submit(() -> {
                if (Thread.currentThread().getName().startsWith("correo-")) aciertos.incrementAndGet();
            });
        }
        executor.getThreadPoolExecutor().shutdown();
        executor.getThreadPoolExecutor().awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS);
        assertThat(aciertos.get()).isEqualTo(8);
    }

    @Test
    void ningunAsyncDeNotificacionEmailServiceQuedaSinNombre() {
        for (Method method : NotificacionEmailService.class.getDeclaredMethods()) {
            Async async = method.getAnnotation(Async.class);
            if (async == null) continue;
            assertThat(async.value())
                    .as("método %s debe nombrar su executor", method.getName())
                    .isEqualTo("correoExecutor");
        }
    }

    @Test
    void alMenosUnCorreoUsaElExecutorDedicado() {
        long conAsync = java.util.Arrays.stream(NotificacionEmailService.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Async.class))
                .count();
        assertThat(conAsync).isGreaterThan(0);
    }
}
