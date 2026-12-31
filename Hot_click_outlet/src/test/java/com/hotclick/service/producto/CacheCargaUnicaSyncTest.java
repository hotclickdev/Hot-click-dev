package com.hotclick.service.producto;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** sync = true: al vencer la caché un solo hilo consulta la base y los demás esperan ese resultado. */
class CacheCargaUnicaSyncTest {

    static class Cargador {
        private final AtomicInteger cargas;

        Cargador(AtomicInteger cargas) {
            this.cargas = cargas;
        }

        @Cacheable(value = "productos-publicos", key = "'unica'", sync = true)
        public String cargar() {
            cargas.incrementAndGet();
            try {
                Thread.sleep(150);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "valor";
        }
    }

    @Configuration
    @EnableCaching
    static class Config {
        final AtomicInteger cargas = new AtomicInteger();

        @Bean Cargador cargador() { return new Cargador(cargas); }

        @Bean CacheManager cacheManager() {
            CaffeineCacheManager manager = new CaffeineCacheManager();
            manager.registerCustomCache("productos-publicos",
                Caffeine.newBuilder().maximumSize(10).expireAfterWrite(10, TimeUnit.SECONDS).build());
            return manager;
        }
    }

    @Test
    void variosHilosConLaMismaClaveCarganUnaSolaVez() throws Exception {
        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext(Config.class)) {
            Config config = ctx.getBean(Config.class);
            Cargador cargador = ctx.getBean(Cargador.class);

            int hilos = 8;
            CountDownLatch salida = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(hilos);
            List<Future<String>> resultados = new ArrayList<>();
            try {
                for (int i = 0; i < hilos; i++) {
                    resultados.add(pool.submit(() -> {
                        salida.await();
                        return cargador.cargar();
                    }));
                }
                salida.countDown();
                for (Future<String> f : resultados) {
                    assertEquals("valor", f.get(5, TimeUnit.SECONDS));
                }
            } finally {
                pool.shutdownNow();
            }
            assertEquals(1, config.cargas.get(), "la carga debe correr una sola vez para todos los hilos");
        }
    }
}
