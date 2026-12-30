package com.hotclick.service.analytics;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.model.AdsInsightDiario;
import com.hotclick.repository.AdsInsightDiarioRepository;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.RequestMatcher;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@DisplayName("Meta insights: consulta a Meta sin transacción activa y guardado atómico del día")
class MetaAdsInsightsSyncServiceTest {

    private static final LocalDate FECHA = LocalDate.of(2026, 12, 27);
    private static final String TOKEN = "TOKEN|prueba";
    private static final String CUENTA = "999999999";

    private RestTemplate http;
    private MockRestServiceServer server;
    private AdsInsightDiarioRepository repo;
    private AdsMetricasService ads;
    private PlatformTransactionManager txManager;
    private List<String> eventos;
    private Boolean txActivaEnLlamada;
    private final List<Boolean> txActivaEnGuardado = new ArrayList<>();
    private String anuncioQueFalla;
    private RuntimeException falloDeGuardado;

    @BeforeEach
    void preparar() {
        eventos = new ArrayList<>();
        txActivaEnLlamada = null;
        txActivaEnGuardado.clear();
        anuncioQueFalla = null;
        falloDeGuardado = null;
        http = new RestTemplate();
        server = MockRestServiceServer.bindTo(http).build();
        repo = mock(AdsInsightDiarioRepository.class);
        ads = mock(AdsMetricasService.class);
        txManager = mock(PlatformTransactionManager.class);
        // Simula el estado del hilo como lo hace el TransactionManager real: activo entre begin y commit/rollback.
        when(txManager.getTransaction(any())).thenAnswer(i -> {
            eventos.add("tx");
            TransactionSynchronizationManager.setActualTransactionActive(true);
            return new SimpleTransactionStatus();
        });
        doAnswer(i -> {
            TransactionSynchronizationManager.setActualTransactionActive(false);
            return null;
        }).when(txManager).commit(any());
        doAnswer(i -> {
            TransactionSynchronizationManager.setActualTransactionActive(false);
            return null;
        }).when(txManager).rollback(any());
    }

    @AfterEach
    void limpiarHilo() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    private MetaAdsInsightsSyncService servicio() {
        return new MetaAdsInsightsSyncService(http, repo, ads, new ObjectMapper(), txManager, TOKEN, CUENTA);
    }

    private void repoVacio() {
        when(repo.findPlataforma(any(), anyString(), anyString(), anyString())).thenReturn(Optional.empty());
        when(repo.save(any())).thenAnswer(inv -> {
            txActivaEnGuardado.add(TransactionSynchronizationManager.isActualTransactionActive());
            eventos.add("save");
            AdsInsightDiario i = inv.getArgument(0);
            if (falloDeGuardado != null && i.getAnuncioId().equals(anuncioQueFalla)) throw falloDeGuardado;
            return i;
        });
    }

    private ResponseActions esperar(AtomicReference<URI> visto) {
        return server.expect((RequestMatcher) req -> {
            visto.set(req.getURI());
            eventos.add("http");
            txActivaEnLlamada = TransactionSynchronizationManager.isActualTransactionActive();
        });
    }

    private static ListAppender<ILoggingEvent> escuchar() {
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        ((Logger) LoggerFactory.getLogger(MetaAdsInsightsSyncService.class)).addAppender(appender);
        return appender;
    }

    private static String avisos(ListAppender<ILoggingEvent> appender) {
        return appender.list.stream().map(ILoggingEvent::getFormattedMessage).reduce("", (a, b) -> a + "\n" + b);
    }

    @Test
    @DisplayName("sin credenciales no llama a Meta ni guarda nada")
    void apagadoSinCredenciales() {
        MetaAdsInsightsSyncService apagado = new MetaAdsInsightsSyncService(
            http, repo, ads, new ObjectMapper(), txManager, "", CUENTA);
        assertThat(apagado.isEnabled()).isFalse();
        assertThat(apagado.syncAyer()).isZero();
        assertThat(apagado.syncFecha(FECHA)).isZero();
        server.verify();
        verifyNoInteractions(repo, ads);
    }

    @Test
    @DisplayName("respuesta normal: guarda la fila, mapea los campos y la URI llega codificada una sola vez")
    void respuestaNormal() {
        repoVacio();
        AtomicReference<URI> visto = new AtomicReference<>();
        esperar(visto).andRespond(withSuccess("""
            {"data":[{"campaign_name":"C1","ad_id":"A1","ad_name":"An1","spend":"1234.5",
                      "impressions":"890","clicks":"12","frequency":"1.25","ctr":"1.3"}]}
            """, MediaType.APPLICATION_JSON));

        int n = servicio().syncFecha(FECHA);

        assertThat(n).isEqualTo(1);
        assertThat(visto.get()).hasToString("https://graph.facebook.com/v21.0/act_999999999/insights"
            + "?level=ad"
            + "&fields=campaign_name,ad_id,ad_name,spend,impressions,clicks,frequency,ctr"
            + "&time_range=%7B%22since%22:%222026-12-27%22,%22until%22:%222026-12-27%22%7D"
            + "&access_token=TOKEN%7Cprueba");
        server.verify();
        assertThat(eventos).containsExactly("http", "tx", "save");

        ArgumentCaptor<AdsInsightDiario> fila = ArgumentCaptor.forClass(AdsInsightDiario.class);
        verify(repo).save(fila.capture());
        AdsInsightDiario i = fila.getValue();
        assertThat(i.getFecha()).isEqualTo(FECHA);
        assertThat(i.getCanal()).isEqualTo("meta");
        assertThat(i.getCampana()).isEqualTo("C1");
        assertThat(i.getAnuncioId()).isEqualTo("A1");
        assertThat(i.getAnuncioNombre()).isEqualTo("An1");
        assertThat(i.getGastoCrc()).isEqualTo(1235);
        assertThat(i.getImpresiones()).isEqualTo(890L);
        assertThat(i.getClics()).isEqualTo(12L);
        assertThat(i.getFrecuencia()).isEqualByComparingTo("1.25");
        assertThat(i.getCtr()).isEqualByComparingTo("1.3");
        verify(ads).upsertGasto(null, FECHA, "meta", "C1", 1235, "sync Meta", "meta_api");
    }

    @Test
    @DisplayName("respuesta sin data: devuelve 0 y no guarda nada")
    void respuestaSinData() {
        repoVacio();
        AtomicReference<URI> visto = new AtomicReference<>();
        esperar(visto).andRespond(withSuccess("{\"paging\":{\"cursors\":{}}}", MediaType.APPLICATION_JSON));

        int n = servicio().syncFecha(FECHA);

        assertThat(n).isZero();
        assertThat(eventos).containsExactly("http");
        assertThat(txActivaEnLlamada).isFalse();
        server.verify();
        verifyNoInteractions(repo, ads);
    }

    @Test
    @DisplayName("error de red: devuelve 0, no guarda y el log trae solo la clase del error")
    void errorDeRed() {
        repoVacio();
        AtomicReference<URI> visto = new AtomicReference<>();
        esperar(visto).andRespond(withException(new IOException("conexion perdida")));
        ListAppender<ILoggingEvent> logs = escuchar();
        int n;
        try {
            n = servicio().syncFecha(FECHA);
        } finally {
            ((Logger) LoggerFactory.getLogger(MetaAdsInsightsSyncService.class)).detachAppender(logs);
        }
        assertThat(n).isZero();
        assertThat(eventos).containsExactly("http");
        assertThat(txActivaEnLlamada).isFalse();
        server.verify();
        verifyNoInteractions(repo, ads);
        String texto = avisos(logs);
        assertThat(texto).contains("clase=ResourceAccessException").contains("estado=-");
        assertThat(texto).doesNotContain(TOKEN).doesNotContain("conexion perdida");
    }

    @Test
    @DisplayName("error HTTP: el log trae el código de estado y no el mensaje ni el cuerpo")
    void errorHttpConEstado() {
        repoVacio();
        AtomicReference<URI> visto = new AtomicReference<>();
        esperar(visto).andRespond(withBadRequest().body("{\"error\":{\"message\":\"Bad Request\"}}"));
        ListAppender<ILoggingEvent> logs = escuchar();
        int n;
        try {
            n = servicio().syncFecha(FECHA);
        } finally {
            ((Logger) LoggerFactory.getLogger(MetaAdsInsightsSyncService.class)).detachAppender(logs);
        }
        assertThat(n).isZero();
        assertThat(eventos).containsExactly("http");
        verifyNoInteractions(repo, ads);
        String texto = avisos(logs);
        assertThat(texto).contains("estado=400");
        assertThat(texto).doesNotContain("Bad Request").doesNotContain(TOKEN);
    }

    @Test
    @DisplayName("fallo al guardar: rollback, ninguna fila queda y devuelve 0")
    void falloAlGuardar() {
        repoVacio();
        anuncioQueFalla = "A2";
        falloDeGuardado = new IllegalStateException("fallo bd");
        AtomicReference<URI> visto = new AtomicReference<>();
        esperar(visto).andRespond(withSuccess("""
            {"data":[{"campaign_name":"C1","ad_id":"A1","ad_name":"An1","spend":"100","impressions":"10","clicks":"1"},
                     {"campaign_name":"C2","ad_id":"A2","ad_name":"An2","spend":"200","impressions":"20","clicks":"2"}]}
            """, MediaType.APPLICATION_JSON));
        ListAppender<ILoggingEvent> logs = escuchar();
        int n;
        try {
            n = servicio().syncFecha(FECHA);
        } finally {
            ((Logger) LoggerFactory.getLogger(MetaAdsInsightsSyncService.class)).detachAppender(logs);
        }
        assertThat(n).isZero();
        assertThat(eventos).containsExactly("http", "tx", "save", "save");
        assertThat(txActivaEnGuardado).containsExactly(true, true);
        verify(txManager, times(1)).rollback(any());
        verify(txManager, never()).commit(any());
        verify(ads, times(1)).upsertGasto(any(), any(), anyString(), anyString(), anyInt(), anyString(), anyString());
        String texto = avisos(logs);
        assertThat(texto).contains("clase=IllegalStateException").contains("estado=-");
        assertThat(texto).doesNotContain("fallo bd").doesNotContain(TOKEN);
    }

    @Test
    @DisplayName("sin transacción activa durante la llamada a Meta; el guardado ocurre dentro de ella")
    void sinTransaccionActivaDuranteLlamada() {
        repoVacio();
        AtomicReference<URI> visto = new AtomicReference<>();
        esperar(visto).andRespond(withSuccess(
            "{\"data\":[{\"campaign_name\":\"C1\",\"ad_id\":\"A1\",\"ad_name\":\"An1\",\"spend\":\"100\",\"impressions\":\"10\",\"clicks\":\"1\"}]}",
            MediaType.APPLICATION_JSON));

        int n = servicio().syncFecha(FECHA);

        assertThat(n).isEqualTo(1);
        assertThat(txActivaEnLlamada).isFalse();
        assertThat(eventos).containsExactly("http", "tx", "save");
        assertThat(txActivaEnGuardado).containsExactly(true);
        server.verify();
    }
}
