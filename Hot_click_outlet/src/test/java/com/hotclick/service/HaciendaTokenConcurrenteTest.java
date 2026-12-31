package com.hotclick.service;

import com.hotclick.model.Empresa;
import com.hotclick.service.hacienda.HaciendaTransitoriaException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Sin red: RestTemplate simulado con Mockito. Verifica el candado por negocio bajo concurrencia. */
@DisplayName("HaciendaTokenService — concurrencia: candado por negocio compatible con hilos virtuales")
class HaciendaTokenConcurrenteTest {

    private RestTemplate rest;
    private HaciendaTokenService svc;
    private AtomicInteger llamadas;

    @BeforeEach
    void setUp() {
        rest = mock(RestTemplate.class);
        TotpSecretEncryptionService enc = mock(TotpSecretEncryptionService.class);
        when(enc.decrypt(any())).thenReturn("clave");
        svc = new HaciendaTokenService(rest, enc);
        llamadas = new AtomicInteger();
    }

    private void responder(AnswerFn respuesta) throws Exception {
        when(rest.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(Map.class)))
            .thenAnswer(inv -> {
                llamadas.incrementAndGet();
                return respuesta.responder(inv.getArgument(0));
            });
    }

    private static ResponseEntity<Map> respuestaToken(String token) {
        return ResponseEntity.ok(Map.of("access_token", token, "expires_in", 1800));
    }

    private static Empresa empresa(Long id, String ambiente) {
        Empresa e = new Empresa();
        e.setId(id);
        e.setUsuarioHacienda("usuario-prueba");
        e.setClaveHaciendaEnc("cifrado");
        e.setAmbienteHacienda(ambiente);
        return e;
    }

    @Test
    @DisplayName("10 hilos del mismo negocio → una sola renovación y todos reciben el mismo token")
    void diezHilosUnSoloToken() throws Exception {
        responder(url -> respuestaToken("tok-unico"));
        Empresa e = empresa(7L, "STAG");
        int hilos = 10;
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            CountDownLatch arranque = new CountDownLatch(hilos);
            List<Future<String>> futuros = java.util.stream.IntStream.range(0, hilos)
                .mapToObj(i -> pool.submit(() -> {
                    arranque.countDown();
                    arranque.await(5, TimeUnit.SECONDS);
                    return svc.getToken(e);
                }))
                .toList();
            for (Future<String> f : futuros) {
                assertThat(f.get(10, TimeUnit.SECONDS)).isEqualTo("tok-unico");
            }
        }
        assertThat(llamadas.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("un negocio bloqueado esperando Hacienda no detiene a otro negocio")
    void dosNegociosAvanzanALaVez() throws Exception {
        CountDownLatch aEsperando = new CountDownLatch(1);
        CountDownLatch liberarA = new CountDownLatch(1);
        responder(url -> {
            if (url.contains("rut-stag")) { // negocio A (STAG) queda esperando la respuesta
                aEsperando.countDown();
                liberarA.await(5, TimeUnit.SECONDS);
                return respuestaToken("tok-A");
            }
            return respuestaToken("tok-B"); // negocio B (PROD) responde de una
        });
        Empresa a = empresa(7L, "STAG");
        Empresa b = empresa(8L, "PROD");
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<String> fa = pool.submit(() -> svc.getToken(a));
            assertThat(aEsperando.await(2, TimeUnit.SECONDS)).isTrue();
            Future<String> fb = pool.submit(() -> svc.getToken(b));
            assertThat(fb.get(2, TimeUnit.SECONDS)).isEqualTo("tok-B"); // B no espera a A
            liberarA.countDown();
            assertThat(fa.get(2, TimeUnit.SECONDS)).isEqualTo("tok-A");
        }
        assertThat(llamadas.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("si la renovación falla, el candado se libera y la siguiente petición reintenta")
    void falloLiberaCandadoYReintenta() throws Exception {
        when(rest.exchange(anyString(), eq(HttpMethod.POST), any(HttpEntity.class), eq(Map.class)))
            .thenThrow(new ResourceAccessException("IdP no responde"))
            .thenAnswer(inv -> respuestaToken("tok-reintento"));
        Empresa e = empresa(7L, "STAG");
        assertThatThrownBy(() -> svc.getToken(e)).isInstanceOf(HaciendaTransitoriaException.class);
        // Otro hilo: el candado es reentrante y en este mismo hilo pasaría aunque no se hubiera liberado.
        assertThat(CompletableFuture.supplyAsync(() -> svc.getToken(e)).get(2, TimeUnit.SECONDS))
            .isEqualTo("tok-reintento");
    }

    @FunctionalInterface
    private interface AnswerFn {
        ResponseEntity<Map> responder(String url) throws Exception;
    }
}
