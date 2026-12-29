package com.hotclick.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.model.Usuario;
import com.hotclick.repository.TelegramVinculacionRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.service.pos.ClienteMostradorResolver;
import com.hotclick.service.telegram.TelegramMessageHandler;
import com.hotclick.service.telegram.TelegramUpdateDedup;
import com.hotclick.service.telegram.TelegramUpdateRouter;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Candados explícitos (ReentrantLock): misma conversación se serializa y un error libera el candado. */
class CandadosVirtualesTest {

    @Test
    void telegram_mismoChat_noSeAtiendeEnParalelo() throws Exception {
        TelegramUpdateRouter r = routerCon(mock(TelegramMessageHandler.class), null);
        TelegramMessageHandler handler = (TelegramMessageHandler) campo(r, "messageHandler");

        CountDownLatch liberar = new CountDownLatch(1);
        CountDownLatch[] entro = { new CountDownLatch(1), new CountDownLatch(1) };
        AtomicInteger indice = new AtomicInteger();
        AtomicInteger enCurso = new AtomicInteger();
        AtomicInteger maxSimultaneos = new AtomicInteger();
        doAnswer(inv -> {
            enCurso.incrementAndGet();
            maxSimultaneos.accumulateAndGet(enCurso.get(), Math::max);
            entro[indice.getAndIncrement()].countDown();
            liberar.await(5, TimeUnit.SECONDS);
            enCurso.decrementAndGet();
            return null;
        }).when(handler).procesarMensaje(any());

        ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor();
        try {
            Future<?> primero = ex.submit(() -> r.procesarUpdate(msg(42L)));
            assertThat(entro[0].await(5, TimeUnit.SECONDS)).isTrue();
            Future<?> segundo = ex.submit(() -> r.procesarUpdate(msg(42L)));
            assertThat(entro[1].await(300, TimeUnit.MILLISECONDS)).isFalse();
            liberar.countDown();
            assertThat(entro[1].await(5, TimeUnit.SECONDS)).isTrue();
            primero.get(5, TimeUnit.SECONDS);
            segundo.get(5, TimeUnit.SECONDS);
        } finally {
            liberar.countDown();
            ex.shutdownNow();
        }
        assertThat(maxSimultaneos.get()).isEqualTo(1);
        verify(handler, times(2)).procesarMensaje(any());
    }

    @Test
    void telegram_errorLiberaElCandado() throws Exception {
        TelegramUpdateRouter r = routerCon(mock(TelegramMessageHandler.class), null);
        TelegramMessageHandler handler = (TelegramMessageHandler) campo(r, "messageHandler");
        AtomicInteger llamadas = new AtomicInteger();
        doAnswer(inv -> {
            if (llamadas.getAndIncrement() == 0) throw new RuntimeException("bd caída");
            return null;
        }).when(handler).procesarMensaje(any());

        assertThatThrownBy(() -> r.procesarUpdate(msg(7L))).isInstanceOf(RuntimeException.class);

        ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor();
        try {
            Future<?> siguiente = ex.submit(() -> r.procesarUpdate(msg(7L)));
            siguiente.get(5, TimeUnit.SECONDS);
        } finally {
            ex.shutdownNow();
        }
        assertThat(llamadas.get()).isEqualTo(2);
    }

    @Test
    void mostrador_dosHilos_creaUnaSolaVez() throws Exception {
        UsuarioRepository repo = mock(UsuarioRepository.class);
        ClienteMostradorResolver resolver = resolverCon(repo);
        Usuario mostrador = new Usuario();
        mostrador.setId(Constants.ID_USUARIO_MOSTRADOR);
        AtomicBoolean filaExiste = new AtomicBoolean(false);
        when(repo.findById(anyLong())).thenAnswer(inv -> filaExiste.get() ? Optional.of(mostrador) : Optional.empty());
        when(repo.findByCorreo(anyString())).thenAnswer(inv -> filaExiste.get() ? Optional.of(mostrador) : Optional.empty());

        CountDownLatch liberar = new CountDownLatch(1);
        CountDownLatch primeroCreando = new CountDownLatch(1);
        CountDownLatch dosCreando = new CountDownLatch(2);
        AtomicInteger creados = new AtomicInteger();
        AtomicInteger enCurso = new AtomicInteger();
        AtomicInteger maxSimultaneos = new AtomicInteger();
        when(repo.saveAndFlush(any())).thenAnswer(inv -> {
            maxSimultaneos.accumulateAndGet(enCurso.incrementAndGet(), Math::max);
            primeroCreando.countDown();
            dosCreando.countDown();
            liberar.await(5, TimeUnit.SECONDS);
            // La fila aparece solo al terminar: sin candado, el segundo hilo también llegaría hasta aquí.
            filaExiste.set(true);
            enCurso.decrementAndGet();
            creados.incrementAndGet();
            return mostrador;
        });

        ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor();
        try {
            Future<Usuario> primero = ex.submit(resolver::mostrador);
            assertThat(primeroCreando.await(5, TimeUnit.SECONDS)).isTrue();
            Future<Usuario> segundo = ex.submit(resolver::mostrador);
            assertThat(dosCreando.await(300, TimeUnit.MILLISECONDS)).isFalse();
            liberar.countDown();
            assertThat(primero.get(5, TimeUnit.SECONDS)).isSameAs(mostrador);
            assertThat(segundo.get(5, TimeUnit.SECONDS)).isSameAs(mostrador);
        } finally {
            liberar.countDown();
            ex.shutdownNow();
        }
        assertThat(creados.get()).isEqualTo(1);
        assertThat(maxSimultaneos.get()).isEqualTo(1);
    }

    @Test
    void mostrador_errorLiberaElCandado() throws Exception {
        UsuarioRepository repo = mock(UsuarioRepository.class);
        ClienteMostradorResolver resolver = resolverCon(repo);
        Usuario mostrador = new Usuario();
        mostrador.setId(Constants.ID_USUARIO_MOSTRADOR);
        AtomicBoolean filaExiste = new AtomicBoolean(false);
        when(repo.findById(anyLong())).thenAnswer(inv -> filaExiste.get() ? Optional.of(mostrador) : Optional.empty());
        when(repo.findByCorreo(anyString())).thenAnswer(inv -> filaExiste.get() ? Optional.of(mostrador) : Optional.empty());
        AtomicInteger intentos = new AtomicInteger();
        when(repo.saveAndFlush(any())).thenAnswer(inv -> {
            if (intentos.getAndIncrement() == 0) throw new RuntimeException("bd caída");
            filaExiste.set(true);
            return mostrador;
        });

        assertThatThrownBy(resolver::mostrador).isInstanceOf(RuntimeException.class);
        assertThat(intentos.get()).isEqualTo(1);

        ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor();
        try {
            Future<Usuario> siguiente = ex.submit(resolver::mostrador);
            assertThat(siguiente.get(5, TimeUnit.SECONDS)).isSameAs(mostrador);
        } finally {
            ex.shutdownNow();
        }
        assertThat(intentos.get()).isEqualTo(2);
    }

    private static TelegramUpdateRouter routerCon(TelegramMessageHandler handler, Object callbackHandler) {
        TelegramUpdateRouter r = new TelegramUpdateRouter();
        ReflectionTestUtils.setField(r, "messageHandler", handler);
        ReflectionTestUtils.setField(r, "callbackHandler", callbackHandler);
        ReflectionTestUtils.setField(r, "vinculacionRepository", mock(TelegramVinculacionRepository.class));
        ReflectionTestUtils.setField(r, "dedup", mock(TelegramUpdateDedup.class));
        return r;
    }

    private static Object campo(Object objetivo, String nombre) {
        return ReflectionTestUtils.getField(objetivo, nombre);
    }

    private static ClienteMostradorResolver resolverCon(UsuarioRepository repo) {
        PlatformTransactionManager tm = mock(PlatformTransactionManager.class);
        when(tm.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        return new ClienteMostradorResolver(repo, tm);
    }

    private static JsonNode msg(long chatId) {
        try {
            return new ObjectMapper().readTree("{\"message\":{\"chat\":{\"id\":" + chatId + "},\"text\":\"hola\"}}");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
