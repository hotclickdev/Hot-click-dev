package com.hotclick.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("[Passkeys] retos pendientes: vencimiento, tope y un solo uso")
class RetosPendientesTest {

    private static final long SEG = 1_000_000_000L;

    private AtomicLong reloj;
    private RetosPendientes<String> retos;

    @BeforeEach
    void preparar() {
        reloj = new AtomicLong(1_000 * SEG);
        retos = new RetosPendientes<>(Duration.ofSeconds(300), 3, reloj::get);
    }

    @Test
    @DisplayName("un reto vigente se entrega una sola vez")
    void unSoloUso() {
        retos.guardar("a@x.com", "reto");

        assertThat(retos.sacar("a@x.com")).isEqualTo("reto");
        assertThat(retos.sacar("a@x.com")).isNull();
    }

    @Test
    @DisplayName("vencimiento: a los 5 minutos ya no se entrega y se borra")
    void vence() {
        retos.guardar("a@x.com", "reto");
        reloj.addAndGet(299 * SEG);
        assertThat(retos.sacar("a@x.com")).isEqualTo("reto");

        retos.guardar("b@x.com", "reto");
        reloj.addAndGet(300 * SEG);
        assertThat(retos.sacar("b@x.com")).isNull();
        assertThat(retos.tamano()).isZero();
    }

    @Test
    @DisplayName("limpieza: borra solo los vencidos, de la punta más vieja")
    void purgaSoloVencidos() {
        retos.guardar("a@x.com", "1");
        reloj.addAndGet(100 * SEG);
        retos.guardar("b@x.com", "2");
        reloj.addAndGet(200 * SEG);   // a: 300 s (vencido), b: 200 s

        assertThat(retos.purgarVencidos()).isEqualTo(1);
        assertThat(retos.tamano()).isEqualTo(1);
        assertThat(retos.sacar("b@x.com")).isEqualTo("2");
    }

    @Test
    @DisplayName("guardar limpia los vencidos aunque nadie llame a la limpieza")
    void guardarLimpia() {
        retos.guardar("a@x.com", "1");
        retos.guardar("b@x.com", "2");
        reloj.addAndGet(301 * SEG);

        retos.guardar("c@x.com", "3");

        assertThat(retos.tamano()).isEqualTo(1);
        assertThat(retos.descartadosPorTope()).isZero();
    }

    @Test
    @DisplayName("tope: al llegar se descartan los más viejos y quedan los últimos")
    void tope() {
        for (int i = 1; i <= 5; i++) {
            retos.guardar("u" + i + "@x.com", "r" + i);
            reloj.addAndGet(SEG);
        }

        assertThat(retos.tamano()).isEqualTo(3);
        assertThat(retos.descartadosPorTope()).isEqualTo(2);
        assertThat(retos.sacar("u1@x.com")).isNull();
        assertThat(retos.sacar("u2@x.com")).isNull();
        assertThat(retos.sacar("u5@x.com")).isEqualTo("r5");
    }

    @Test
    @DisplayName("volver a pedir con la misma clave reemplaza el reto, renueva el plazo y no cuenta dos veces")
    void mismaClaveReemplaza() {
        retos.guardar("a@x.com", "viejo");
        retos.guardar("b@x.com", "otro");
        reloj.addAndGet(200 * SEG);
        retos.guardar("a@x.com", "nuevo");
        reloj.addAndGet(150 * SEG);   // el primer a@ ya habría vencido; el nuevo no

        assertThat(retos.tamano()).isEqualTo(2);
        retos.purgarVencidos();
        assertThat(retos.sacar("a@x.com")).isEqualTo("nuevo");
        assertThat(retos.sacar("b@x.com")).isNull();
    }

    @Test
    @DisplayName("con muchos hilos guardando a la vez, el total nunca pasa el tope")
    void concurrenteNoPasaElTope() throws Exception {
        RetosPendientes<String> grande = new RetosPendientes<>(Duration.ofMinutes(5), 50);
        int hilos = 8;
        ExecutorService pool = Executors.newFixedThreadPool(hilos);
        try {
            CountDownLatch salida = new CountDownLatch(1);
            CountDownLatch fin = new CountDownLatch(hilos);
            for (int h = 0; h < hilos; h++) {
                int id = h;
                pool.submit(() -> {
                    try {
                        salida.await();
                        for (int i = 0; i < 500; i++) grande.guardar("h" + id + "-" + i, "r");
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        fin.countDown();
                    }
                });
            }
            salida.countDown();
            assertThat(fin.await(30, TimeUnit.SECONDS)).isTrue();

            assertThat(grande.tamano()).isEqualTo(50);
            assertThat(grande.descartadosPorTope()).isEqualTo(hilos * 500L - 50);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("parámetros inválidos se rechazan")
    void parametrosInvalidos() {
        assertThatThrownBy(() -> new RetosPendientes<String>(Duration.ZERO, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RetosPendientes<String>(Duration.ofSeconds(1), 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
