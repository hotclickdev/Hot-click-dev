package com.hotclick.service.copilot;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("AiCopilotStreamProcessor libera candados SSE en todos los cierres")
class AiCopilotStreamProcessorTest {

    private final AiCopilotStreamProcessor processor = new AiCopilotStreamProcessor(new ObjectMapper());

    @Test
    @DisplayName("Cierre normal: envía eventos, completa el emisor y quita la entrada del mapa")
    void cierreNormal_quitaEntradaDelMapa() {
        int base = processor.candadosActivos();
        AtomicInteger duranteEnvio = new AtomicInteger(-1);
        FakeSseEmitter emitter = new FakeSseEmitter() {
            @Override
            protected void alEnviar() {
                duranteEnvio.set(processor.candadosActivos());
            }
        };

        processor.streamText(emitter, "Hola mundo");

        assertThat(duranteEnvio.get()).isEqualTo(base + 1);
        assertThat(emitter.envios()).isEqualTo(2);
        assertThat(emitter.completados()).isEqualTo(1);
        assertThat(processor.candadosActivos()).isEqualTo(base);
    }

    @Test
    @DisplayName("Error de envío (IOException): quita la entrada del mapa en el primer o segundo evento")
    void errorDeEnvio_ioException_quitaEntradaDelMapa() {
        int base = processor.candadosActivos();
        AtomicInteger duranteFallo = new AtomicInteger(-1);
        FakeSseEmitter fallaAlPrimerEnvio = new FakeSseEmitter() {
            @Override
            protected void alEnviar() throws IOException {
                duranteFallo.set(processor.candadosActivos());
                throw new IOException("tubería rota");
            }
        };

        processor.streamText(fallaAlPrimerEnvio, "Respuesta");

        assertThat(duranteFallo.get()).isEqualTo(base + 1);
        assertThat(processor.candadosActivos()).isEqualTo(base);

        // También cuando falla en el segundo evento ("done") o en sendError
        FakeSseEmitter fallaEnSegundoEnvio = new FakeSseEmitter();
        fallaEnSegundoEnvio.fallarEnEnvioNumero(2);
        processor.streamText(fallaEnSegundoEnvio, " Parcial ");
        assertThat(fallaEnSegundoEnvio.envios()).isEqualTo(1);
        assertThat(processor.candadosActivos()).isEqualTo(base);

        FakeSseEmitter fallaEnError = new FakeSseEmitter();
        fallaEnError.fallarEnEnvioNumero(1);
        processor.sendError(fallaEnError, "No disponible");
        assertThat(processor.candadosActivos()).isEqualTo(base);
    }

    @Test
    @DisplayName("Doble cierre: llamar al cierre dos veces no lanza error ni vuelve a crear la entrada")
    void dobleCierre_sinErrorNiEntradaNueva() {
        int base = processor.candadosActivos();
        FakeSseEmitter emitter = new FakeSseEmitter();
        emitter.fallarSiCompletaMasDeUnaVez(true);

        processor.streamText(emitter, "Listo");
        assertThat(processor.candadosActivos()).isEqualTo(base);
        assertThat(emitter.completados()).isEqualTo(1);

        assertThatCode(() -> {
            AiCopilotStreamProcessor.cerrar(emitter);
            AiCopilotStreamProcessor.cerrar(emitter);
            emitter.dispararCompletion();
        }).doesNotThrowAnyException();

        assertThat(emitter.completados()).isEqualTo(1);
        assertThat(processor.candadosActivos()).isEqualTo(base);

        // También doble cierre directo sin envíos previos
        FakeSseEmitter sinEnvios = new FakeSseEmitter();
        sinEnvios.fallarSiCompletaMasDeUnaVez(true);
        assertThatCode(() -> {
            AiCopilotStreamProcessor.cerrar(sinEnvios);
            AiCopilotStreamProcessor.cerrar(sinEnvios);
        }).doesNotThrowAnyException();
        assertThat(sinEnvios.completados()).isEqualTo(1);
        assertThat(processor.candadosActivos()).isEqualTo(base);
    }

    @Test
    @DisplayName("Envío tardío: tras cierre normal o tras IOException se ignora sin recrear la entrada")
    void envioTardio_seIgnoraSinRecrearEntrada() throws Exception {
        int base = processor.candadosActivos();

        // 1) Tras cierre normal
        FakeSseEmitter cerradoNormal = new FakeSseEmitter();
        processor.streamText(cerradoNormal, "Primero");
        assertThat(cerradoNormal.envios()).isEqualTo(2);
        assertThat(processor.candadosActivos()).isEqualTo(base);

        processor.streamText(cerradoNormal, "Tardío");
        processor.sendError(cerradoNormal, "Error tardío");
        AiCopilotStreamProcessor.enviar(cerradoNormal, SseEmitter.event().name("ping").data("{}"));

        assertThat(cerradoNormal.envios()).isEqualTo(2);
        assertThat(cerradoNormal.completados()).isEqualTo(1);
        assertThat(processor.candadosActivos()).isEqualTo(base);

        // 2) Tras IOException (aunque luego el emisor ya no lanzara IOException)
        FakeSseEmitter cerradoPorError = new FakeSseEmitter();
        cerradoPorError.fallarSoloElPrimero(true);

        assertThatThrownBy(() ->
            AiCopilotStreamProcessor.enviar(cerradoPorError, SseEmitter.event().name("delta").data("{}"))
        ).isInstanceOf(IOException.class);
        assertThat(processor.candadosActivos()).isEqualTo(base);

        AiCopilotStreamProcessor.enviar(cerradoPorError, SseEmitter.event().name("ping").data("{}"));
        processor.sendError(cerradoPorError, "Error tardío");

        assertThat(cerradoPorError.enviosExitosos()).isZero();
        assertThat(processor.candadosActivos()).isEqualTo(base);
    }

    @Test
    @DisplayName("Vencimiento y corte del cliente: liberan la entrada e ignoran envíos posteriores")
    void vencimientoYCorteDelCliente_liberanEntrada() throws Exception {
        int base = processor.candadosActivos();

        // Vencimiento (onTimeout) con candado activo
        FakeSseEmitter porVencimiento = new FakeSseEmitter();
        AiCopilotStreamProcessor.enviar(porVencimiento, SseEmitter.event().name("ping").data("{}"));
        assertThat(processor.candadosActivos()).isEqualTo(base + 1);

        porVencimiento.dispararTimeout();
        assertThat(porVencimiento.completados()).isEqualTo(1);
        assertThat(processor.candadosActivos()).isEqualTo(base);

        AiCopilotStreamProcessor.enviar(porVencimiento, SseEmitter.event().name("ping").data("{}"));
        assertThat(porVencimiento.envios()).isEqualTo(1);
        assertThat(processor.candadosActivos()).isEqualTo(base);

        // Corte del cliente (onError) con candado activo
        FakeSseEmitter porCorteError = new FakeSseEmitter();
        AiCopilotStreamProcessor.enviar(porCorteError, SseEmitter.event().name("ping").data("{}"));
        assertThat(processor.candadosActivos()).isEqualTo(base + 1);

        porCorteError.dispararError(new IOException("cliente cerró pestaña"));
        assertThat(processor.candadosActivos()).isEqualTo(base);

        processor.streamText(porCorteError, "Tardío");
        assertThat(porCorteError.envios()).isEqualTo(1);
        assertThat(processor.candadosActivos()).isEqualTo(base);

        // Cierre del contenedor (onCompletion) antes del primer envío con startHeartbeat
        FakeSseEmitter porCompletion = new FakeSseEmitter();
        try (AutoCloseable ignored = processor.startHeartbeat(porCompletion)) {
            porCompletion.dispararCompletion();
            assertThat(processor.candadosActivos()).isEqualTo(base);
        }
        processor.streamText(porCompletion, "Tardío");
        assertThat(porCompletion.envios()).isZero();
        assertThat(processor.candadosActivos()).isEqualTo(base);
    }

    @Test
    @DisplayName("Concurrencia: no quita el candado mientras otro hilo envía ni usa candados distintos")
    void concurrencia_mismoCandadoYLimpiezaAlFinal() throws Exception {
        int base = processor.candadosActivos();
        CountDownLatch dentroDePrimerEnvio = new CountDownLatch(1);
        CountDownLatch liberarPrimerEnvio = new CountDownLatch(1);
        AtomicInteger hilosDentro = new AtomicInteger(0);
        AtomicBoolean solapamiento = new AtomicBoolean(false);

        FakeSseEmitter emitter = new FakeSseEmitter() {
            private final AtomicBoolean primero = new AtomicBoolean(true);

            @Override
            protected void alEnviar() throws IOException {
                if (hilosDentro.incrementAndGet() > 1) {
                    solapamiento.set(true);
                }
                try {
                    if (primero.compareAndSet(true, false)) {
                        dentroDePrimerEnvio.countDown();
                        try {
                            assertThat(liberarPrimerEnvio.await(5, TimeUnit.SECONDS)).isTrue();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        throw new IOException("corte a mitad de envío");
                    }
                } finally {
                    hilosDentro.decrementAndGet();
                }
            }

            @Override
            protected void alCompletar() {
                if (hilosDentro.incrementAndGet() > 1) {
                    solapamiento.set(true);
                }
                hilosDentro.decrementAndGet();
            }
        };

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> hilo1 = pool.submit(() -> {
                try {
                    AiCopilotStreamProcessor.enviar(emitter, SseEmitter.event().name("ping").data("{}"));
                } catch (IOException expected) {
                    // esperado en el corte simulado
                }
            });

            assertThat(dentroDePrimerEnvio.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(processor.candadosActivos()).isEqualTo(base + 1);

            Future<?> hilo2 = pool.submit(() -> processor.streamText(emitter, "Respuesta concurrente"));
            Thread.sleep(50);
            // Mientras hilo1 sigue enviando, la entrada permanece en el mapa y hilo2 espera en el mismo candado
            assertThat(processor.candadosActivos()).isEqualTo(base + 1);
            assertThat(solapamiento.get()).isFalse();

            liberarPrimerEnvio.countDown();
            hilo1.get(5, TimeUnit.SECONDS);
            hilo2.get(5, TimeUnit.SECONDS);

            assertThat(solapamiento.get()).isFalse();
            // Tras el IOException de hilo1, el envío en espera de hilo2 se ignora y el mapa queda limpio
            assertThat(emitter.enviosExitosos()).isZero();
            assertThat(processor.candadosActivos()).isEqualTo(base);
        } finally {
            pool.shutdownNow();
        }
    }

    private static class FakeSseEmitter extends SseEmitter {
        private final AtomicInteger totalIntentosEnvio = new AtomicInteger();
        private final AtomicInteger enviosExitosos = new AtomicInteger();
        private final AtomicInteger completados = new AtomicInteger();
        private final List<Runnable> onCompletionCallbacks = new CopyOnWriteArrayList<>();
        private final List<Runnable> onTimeoutCallbacks = new CopyOnWriteArrayList<>();
        private final List<Consumer<Throwable>> onErrorCallbacks = new CopyOnWriteArrayList<>();
        private volatile int fallarEnIntento = -1;
        private volatile boolean fallarSoloPrimero = false;
        private volatile boolean estrictoUnSoloComplete = false;

        FakeSseEmitter() {
            super(60_000L);
        }

        void fallarEnEnvioNumero(int intento) {
            this.fallarEnIntento = intento;
        }

        void fallarSoloElPrimero(boolean activar) {
            this.fallarSoloPrimero = activar;
        }

        void fallarSiCompletaMasDeUnaVez(boolean activar) {
            this.estrictoUnSoloComplete = activar;
        }

        int envios() {
            return enviosExitosos.get();
        }

        int enviosExitosos() {
            return enviosExitosos.get();
        }

        int completados() {
            return completados.get();
        }

        protected void alEnviar() throws IOException {
        }

        protected void alCompletar() {
        }

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            int intento = totalIntentosEnvio.incrementAndGet();
            alEnviar();
            if (fallarSoloPrimero && intento == 1) {
                throw new IOException("fallo simulado en primer envío");
            }
            if (fallarEnIntento == intento) {
                throw new IOException("fallo simulado en envío #" + intento);
            }
            enviosExitosos.incrementAndGet();
        }

        @Override
        public synchronized void complete() {
            alCompletar();
            int n = completados.incrementAndGet();
            if (estrictoUnSoloComplete && n > 1) {
                throw new IllegalStateException("complete() invocado más de una vez");
            }
            super.complete();
        }

        @Override
        public synchronized void onCompletion(Runnable callback) {
            onCompletionCallbacks.add(callback);
            super.onCompletion(callback);
        }

        @Override
        public synchronized void onTimeout(Runnable callback) {
            onTimeoutCallbacks.add(callback);
            super.onTimeout(callback);
        }

        @Override
        public synchronized void onError(Consumer<Throwable> callback) {
            onErrorCallbacks.add(callback);
            super.onError(callback);
        }

        void dispararCompletion() {
            for (Runnable cb : onCompletionCallbacks) {
                cb.run();
            }
        }

        void dispararTimeout() {
            for (Runnable cb : onTimeoutCallbacks) {
                cb.run();
            }
        }

        void dispararError(Throwable t) {
            for (Consumer<Throwable> cb : onErrorCallbacks) {
                cb.accept(t);
            }
        }
    }
}
