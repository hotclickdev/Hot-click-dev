package com.hotclick.service.producto;

import com.hotclick.config.CacheConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("N-032 - Reserva de la clave de idempotencia del alta")
class ProductoIdempotencyServiceTest {

    private final ProductoIdempotencyService servicio =
        new ProductoIdempotencyService(new CacheConfig().cacheManager());

    @Test
    @DisplayName("de varios envíos simultáneos con la misma clave solo uno la reserva")
    void soloUnoReserva() throws Exception {
        int hilos = 16;
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        try {
            CountDownLatch salida = new CountDownLatch(1);
            List<Future<Boolean>> intentos = new ArrayList<>();
            for (int i = 0; i < hilos; i++) {
                intentos.add(pool.submit(() -> {
                    salida.await();
                    return servicio.reservar(1L, "clave-a");
                }));
            }
            salida.countDown();
            int reservas = 0;
            for (Future<Boolean> intento : intentos) {
                if (intento.get(10, TimeUnit.SECONDS)) reservas++;
            }
            assertThat(reservas).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("liberar permite reintentar con la misma clave")
    void liberarPermiteReintentar() {
        assertThat(servicio.reservar(1L, "clave-b")).isTrue();
        assertThat(servicio.reservar(1L, "clave-b")).isFalse();
        servicio.liberar(1L, "clave-b");
        assertThat(servicio.reservar(1L, "clave-b")).isTrue();
    }

    @Test
    @DisplayName("la clave de un negocio no bloquea a otro")
    void aisladaPorNegocio() {
        assertThat(servicio.reservar(1L, "clave-c")).isTrue();
        assertThat(servicio.reservar(2L, "clave-c")).isTrue();
    }

    @Test
    @DisplayName("sin clave (clientes viejos) nunca bloquea")
    void sinClave() {
        assertThat(servicio.reservar(1L, null)).isTrue();
        assertThat(servicio.reservar(1L, null)).isTrue();
        assertThat(servicio.reservar(1L, " ")).isTrue();
        servicio.liberar(1L, null);
    }
}
