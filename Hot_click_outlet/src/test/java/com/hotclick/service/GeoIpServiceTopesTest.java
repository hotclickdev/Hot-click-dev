package com.hotclick.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.hotclick.repository.SecurityAuditLogRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("GeoIpService: tope de memoria en las cachés y de consultas externas simultáneas")
class GeoIpServiceTopesTest {

    /** Rango de documentación (RFC 5737), no es una IP real. */
    private static final String IP_QA = "203.0.113.7";
    private static final String RESPUESTA_LIMPIA =
        "{\"status\":\"success\",\"isp\":\"ISP Limpio QA\",\"org\":\"Org Limpia QA\",\"city\":\"SJ\","
            + "\"regionName\":\"SJ\",\"country\":\"CR\",\"data\":{\"abuseConfidenceScore\":0,\"totalReports\":0}}";

    private final SecurityDetectionService deteccion = mock(SecurityDetectionService.class);
    private final HttpClient http = mock(HttpClient.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private GeoIpService geo;
    private Semaphore permisos;

    @BeforeEach
    void preparar() {
        SecurityAuditService audit =
            new SecurityAuditService(mock(SecurityAuditLogRepository.class), new ObjectMapper());
        geo = new GeoIpService(deteccion, audit, new ObjectMapper());
        ReflectionTestUtils.setField(geo, "http", http);
        ReflectionTestUtils.setField(geo, "geoIpEnabled", true);
        ReflectionTestUtils.setField(geo, "geoIpUrl", "https://geo.example/{ip}");
        ReflectionTestUtils.setField(geo, "abuseIpDbKey", "clave-de-prueba");
        permisos = (Semaphore) ReflectionTestUtils.getField(geo, "consultasExternas");
        logs.start();
        ((Logger) LoggerFactory.getLogger(GeoIpService.class)).addAppender(logs);
    }

    @AfterEach
    void limpiar() {
        ((Logger) LoggerFactory.getLogger(GeoIpService.class)).detachAppender(logs);
    }

    @SuppressWarnings("unchecked")
    private void responderConRetardo(long ms, CountDownLatch fin, AtomicInteger enVuelo, AtomicInteger maximo) {
        when(http.sendAsync(any(), any(HttpResponse.BodyHandler.class))).thenAnswer(inv -> {
            maximo.accumulateAndGet(enVuelo.incrementAndGet(), Math::max);
            try {
                Thread.sleep(ms);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                enVuelo.decrementAndGet();
                fin.countDown();
            }
            HttpResponse<String> resp = mock(HttpResponse.class);
            when(resp.statusCode()).thenReturn(200);
            when(resp.body()).thenReturn(RESPUESTA_LIMPIA);
            return CompletableFuture.completedFuture(resp);
        });
    }

    @Test
    @DisplayName("con muchas IPs en vuelo nunca hay más de 4 consultas externas a la vez")
    void maximoCuatroConsultasSimultaneas() throws Exception {
        int ips = 12;
        CountDownLatch fin = new CountDownLatch(2 * ips);
        AtomicInteger enVuelo = new AtomicInteger();
        AtomicInteger maximo = new AtomicInteger();
        responderConRetardo(150, fin, enVuelo, maximo);

        for (int i = 0; i < ips; i++) {
            geo.checkAsync("203.0.113." + (10 + i), (long) i, "prueba.qa@example.com");
        }

        assertThat(fin.await(20, TimeUnit.SECONDS)).isTrue();
        verify(http, times(2 * ips)).sendAsync(any(), any(HttpResponse.BodyHandler.class));
        assertThat(maximo.get()).isGreaterThan(0).isLessThanOrEqualTo(4);
        // El permiso se devuelve en el finally, después del latch: se espera a que vuelvan los 4.
        assertThat(permisos.tryAcquire(4, 5, TimeUnit.SECONDS)).isTrue();
        permisos.release(4);
        assertThat(permisos.availablePermits()).isEqualTo(4);
    }

    @Test
    @DisplayName("una consulta que falla libera su permiso: 6 intentos seguidos superan el tope de 4")
    void unFalloLiberaElPermiso() throws Exception {
        when(http.sendAsync(any(), any(HttpResponse.BodyHandler.class)))
            .thenReturn(CompletableFuture.failedFuture(new IOException("fallo de red simulado")));

        for (int i = 0; i < 6; i++) {
            ReflectionTestUtils.invokeMethod(geo, "checkGeoIp", "203.0.113." + (20 + i), 7L, "prueba.qa@example.com");
        }

        verify(http, times(6)).sendAsync(any(), any(HttpResponse.BodyHandler.class));
        assertThat(permisos.availablePermits()).isEqualTo(4);
    }

    @Test
    @DisplayName("sin permiso disponible la consulta se descarta y se avisa sin escribir la IP")
    void sinPermisoSeDescartaSinIp() throws Exception {
        Semaphore agotado = mock(Semaphore.class);
        when(agotado.tryAcquire(anyLong(), any())).thenReturn(false);
        ReflectionTestUtils.setField(geo, "consultasExternas", agotado);

        ReflectionTestUtils.invokeMethod(geo, "checkGeoIp", IP_QA, 7L, "prueba.qa@example.com");

        verify(http, never()).sendAsync(any(), any(HttpResponse.BodyHandler.class));
        verify(agotado, never()).release();
        assertThat(logs.list).filteredOn(e -> e.getLevel() == Level.WARN)
            .anySatisfy(e -> assertThat(e.getFormattedMessage())
                .contains("Tope de 4 consultas simultáneas").doesNotContain(IP_QA));
    }

    @Test
    @DisplayName("con el tope saturado el aviso sale una sola vez por minuto")
    void avisoDeTopeNoInundaElLog() throws Exception {
        Semaphore agotado = mock(Semaphore.class);
        when(agotado.tryAcquire(anyLong(), any())).thenReturn(false);
        ReflectionTestUtils.setField(geo, "consultasExternas", agotado);

        for (int i = 0; i < 20; i++) {
            ReflectionTestUtils.invokeMethod(geo, "checkGeoIp", "203.0.113." + (40 + i), 7L, "prueba.qa@example.com");
        }

        verify(agotado, times(20)).tryAcquire(anyLong(), any());
        assertThat(logs.list).filteredOn(e -> e.getLevel() == Level.WARN).hasSize(1);
    }

    @Test
    @DisplayName("las dos cachés tienen tope de 10 000 entradas y vencen a las 24 horas")
    void cachesConTopeYVencimiento() {
        Cache<String, ?> prison = (Cache<String, ?>) ReflectionTestUtils.getField(geo, "prisonCache");
        Cache<String, ?> abuse = (Cache<String, ?>) ReflectionTestUtils.getField(geo, "abuseCache");

        assertThat(prison).isNotNull();
        assertThat(abuse).isNotNull();
        for (Cache<String, ?> cache : new Cache[] {prison, abuse}) {
            assertThat(cache.policy().eviction().orElseThrow().getMaximum()).isEqualTo(10_000L);
            assertThat(cache.policy().expireAfterWrite().orElseThrow().getExpiresAfter(TimeUnit.HOURS)).isEqualTo(24);
        }
    }
}
