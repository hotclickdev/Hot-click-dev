package com.hotclick.integration;

import org.mockito.Mockito;
import org.mockito.invocation.InvocationOnMock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Apoyo de las pruebas de N hilos. Toda espera tiene un máximo: una regresión falla, no cuelga la suite. */
final class HilosEnParalelo {

    private static final int MAX_ARRANQUE_S = 10;
    private static final int MAX_TAREA_S = 30;

    private HilosEnParalelo() {}

    /**
     * Ejecuta cada tarea en su hilo, con salida común, y devuelve por orden su resultado o la excepción que lanzó.
     * Usar como mucho 8 hilos: el pool de conexiones de las pruebas es de 10.
     */
    static List<Object> correr(List<? extends Callable<?>> tareas) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tareas.size());
        try {
            CountDownLatch listos = new CountDownLatch(tareas.size());
            List<Future<Object>> futuros = new ArrayList<>();
            for (Callable<?> tarea : tareas) {
                futuros.add(pool.submit(() -> {
                    listos.countDown();
                    assertThat(listos.await(MAX_ARRANQUE_S, TimeUnit.SECONDS)).as("arranque común").isTrue();
                    try {
                        return tarea.call();
                    } catch (Exception e) {
                        return e;
                    }
                }));
            }
            List<Object> resultados = new ArrayList<>();
            for (Future<Object> f : futuros) resultados.add(f.get(MAX_TAREA_S, TimeUnit.SECONDS));
            return resultados;
        } finally {
            pool.shutdownNow();
        }
    }

    static List<Object> repetir(int hilos, Callable<?> tarea) throws Exception {
        List<Callable<?>> tareas = new ArrayList<>();
        for (int i = 0; i < hilos; i++) tareas.add(tarea);
        return correr(tareas);
    }

    static long exitos(List<Object> resultados) {
        return resultados.stream().filter(r -> !(r instanceof Throwable)).count();
    }

    static long de(List<Object> resultados, Class<?> tipo) {
        return resultados.stream().filter(tipo::isInstance).count();
    }

    /** Llama al bean real detrás de un {@code @MockitoSpyBean}; sirve también con repositorios (proxy de interfaz). */
    static Object real(InvocationOnMock inv) throws Throwable {
        return Mockito.mockingDetails(inv.getMock()).getMockCreationSettings().getDefaultAnswer().answer(inv);
    }

    /**
     * Punto de encuentro que ensancha la ventana de la carrera: los hilos se esperan entre la lectura y la escritura.
     * Si no llegan todos dentro del máximo (porque el código ya los serializa con un bloqueo) se abre y siguen.
     */
    static final class Cita {
        private static final long MAX_MS = 1_000;
        private final CountDownLatch faltan;

        Cita(int hilos) {
            faltan = new CountDownLatch(hilos);
        }

        void esperar() throws InterruptedException {
            faltan.countDown();
            if (!faltan.await(MAX_MS, TimeUnit.MILLISECONDS)) {
                while (faltan.getCount() > 0) faltan.countDown();
            }
        }
    }
}
