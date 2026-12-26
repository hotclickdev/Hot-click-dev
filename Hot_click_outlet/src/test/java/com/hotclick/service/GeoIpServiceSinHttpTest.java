package com.hotclick.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.repository.SecurityAuditLogRepository;
import com.hotclick.security.SecurityEventSeverity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("GeoIpService: la IP del login no sale sin cifrar ni queda en los logs")
class GeoIpServiceSinHttpTest {

    /** Rango de documentación (RFC 5737), no es una IP real. */
    private static final String IP_QA = "203.0.113.7";
    private static final String CORREO_QA = "prueba.qa@example.com";
    private static final String URL_HTTPS = "https://geo.example/{ip}?fields=isp";
    private static final String RESPUESTA_PENAL =
        "{\"status\":\"success\",\"country\":\"PRUEBA QA\",\"isp\":\"Sistema Penitenciario\",\"org\":\"PRUEBA QA\"}";

    private final SecurityDetectionService deteccion = mock(SecurityDetectionService.class);
    private final HttpClient http = mock(HttpClient.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final Logger logGeo = (Logger) LoggerFactory.getLogger(GeoIpService.class);
    private final Logger logAudit = (Logger) LoggerFactory.getLogger(SecurityAuditService.class);
    private Level nivelPrevio;
    private Level nivelPrevioAudit;
    private GeoIpService geo;

    @BeforeEach
    void preparar() {
        SecurityAuditService audit =
            new SecurityAuditService(mock(SecurityAuditLogRepository.class), new ObjectMapper());
        geo = new GeoIpService(deteccion, audit, new ObjectMapper());
        ReflectionTestUtils.setField(geo, "http", http);
        nivelPrevio = logGeo.getLevel();
        nivelPrevioAudit = logAudit.getLevel();
        logGeo.setLevel(Level.DEBUG);
        logAudit.setLevel(Level.INFO);
        logs.start();
        logGeo.addAppender(logs);
        logAudit.addAppender(logs);
    }

    @AfterEach
    void limpiar() {
        logGeo.detachAppender(logs);
        logAudit.detachAppender(logs);
        logGeo.setLevel(nivelPrevio);
        logAudit.setLevel(nivelPrevioAudit);
    }

    @Test
    @DisplayName("sin configurar nada no hay ninguna petición")
    void apagadoPorDefecto() throws Exception {
        geo.checkAsync(IP_QA, 7L, CORREO_QA);
        verificarSinPeticiones();
    }

    @Test
    @DisplayName("con URL https pero el interruptor apagado no hay ninguna petición")
    void interruptorApagado() throws Exception {
        configurar(false, URL_HTTPS);
        geo.checkAsync(IP_QA, 7L, CORREO_QA);
        verificarSinPeticiones();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "http://geo.example/{ip}", "HTTP://geo.example/{ip}",
        "geo.example/{ip}", "ftp://geo.example/{ip}", "https://geo.example/sin-marcador"})
    @DisplayName("encendido con una URL que no es https (o sin {ip}) equivale a apagado")
    void urlNoCifradaSeIgnora(String url) throws Exception {
        configurar(true, url);
        // Directo al check: la barrera no puede depender solo de checkAsync
        ReflectionTestUtils.invokeMethod(geo, "checkGeoIp", IP_QA, 7L, CORREO_QA);
        geo.checkAsync(IP_QA, 7L, CORREO_QA);
        verificarSinPeticiones();
    }

    @Test
    @DisplayName("encendido con https consulta cifrado, con timeout corto, y genera la alerta")
    void encendidoConHttps() throws Exception {
        configurar(true, URL_HTTPS);
        responder(200, RESPUESTA_PENAL);

        geo.checkAsync(IP_QA, 7L, CORREO_QA);

        verify(deteccion, timeout(5000)).generateAlert(eq("PRISON_IP_DETECTED"),
            eq(SecurityEventSeverity.CRITICAL), eq(IP_QA), eq(7L), anyString(), anyString());
        HttpRequest enviada = capturarPeticion();
        assertThat(enviada.uri()).hasScheme("https").hasHost("geo.example");
        assertThat(enviada.timeout().orElseThrow()).isLessThanOrEqualTo(Duration.ofSeconds(3));
    }

    @Test
    @DisplayName("la alerta no escribe la IP completa en los logs, tampoco en la línea [SEC]")
    void alertaSinIpEnLogs() throws Exception {
        configurar(true, URL_HTTPS);
        responder(200, RESPUESTA_PENAL);

        ReflectionTestUtils.invokeMethod(geo, "checkGeoIp", IP_QA, 7L, CORREO_QA);

        assertThat(logs.list).anyMatch(e -> e.getFormattedMessage().startsWith("[SEC]"))
            .anyMatch(e -> e.getFormattedMessage().startsWith("[GEOIP]"));
        verificarLogsSinIp();
    }

    @ParameterizedTest
    @ValueSource(strings = {"checkGeoIp", "checkAbuseIpDb"})
    @DisplayName("si el proveedor falla no se propaga el error ni se escribe la IP")
    void falloSilencioso(String metodo) throws Exception {
        configurar(true, URL_HTTPS);
        ReflectionTestUtils.setField(geo, "abuseIpDbKey", "clave-de-prueba");
        when(http.send(any(), any())).thenThrow(new IOException("fallo hacia https://geo.example/" + IP_QA));

        assertThatCode(() -> ReflectionTestUtils.invokeMethod(geo, metodo, IP_QA, 7L, CORREO_QA))
            .doesNotThrowAnyException();

        assertThat(logs.list).isNotEmpty();
        verificarLogsSinIp();
        verify(deteccion, never()).generateAlert(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("AbuseIPDB sigue funcionando por https con la geolocalización apagada")
    void abuseIpDbIndependiente() throws Exception {
        ReflectionTestUtils.setField(geo, "abuseIpDbKey", "clave-de-prueba");
        responder(200, "{\"data\":{\"abuseConfidenceScore\":90}}");

        geo.checkAsync(IP_QA, 7L, CORREO_QA);

        verify(deteccion, timeout(5000)).generateAlert(eq("ABUSIVE_IP_DETECTED"),
            eq(SecurityEventSeverity.CRITICAL), eq(IP_QA), eq(7L), anyString(), anyString());
        assertThat(capturarPeticion().uri()).hasScheme("https").hasHost("api.abuseipdb.com");
    }

    @Test
    @DisplayName("el cliente HTTP real no sigue redirecciones y conecta con timeout corto")
    void clienteSinRedirecciones() {
        GeoIpService real = new GeoIpService(deteccion, mock(SecurityAuditService.class), new ObjectMapper());
        HttpClient cliente = (HttpClient) ReflectionTestUtils.getField(real, "http");
        assertThat(cliente).isNotNull();
        assertThat(cliente.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
        assertThat(cliente.connectTimeout().orElseThrow()).isLessThanOrEqualTo(Duration.ofSeconds(2));
    }

    @Test
    @DisplayName("Spring lee hotclick.geoip.* y sin propiedades queda apagado")
    void propiedadesDeSpring() {
        ApplicationContextRunner contexto = new ApplicationContextRunner()
            .withBean(GeoIpService.class, () -> new GeoIpService(null, null, null)); // solo importan los @Value

        contexto.run(c -> assertThat(activo(c.getBean(GeoIpService.class))).isFalse());
        contexto.withPropertyValues("hotclick.geoip.enabled=true", "hotclick.geoip.url=" + URL_HTTPS)
            .run(c -> assertThat(activo(c.getBean(GeoIpService.class))).isTrue());
    }

    private static Boolean activo(GeoIpService servicio) {
        return ReflectionTestUtils.invokeMethod(servicio, "geoIpActivo");
    }

    private void configurar(boolean encendido, String url) {
        ReflectionTestUtils.setField(geo, "geoIpEnabled", encendido);
        ReflectionTestUtils.setField(geo, "geoIpUrl", url);
    }

    @SuppressWarnings("unchecked")
    private void responder(int estado, String cuerpo) throws Exception {
        HttpResponse<Object> resp = mock(HttpResponse.class);
        when(resp.statusCode()).thenReturn(estado);
        when(resp.body()).thenReturn(cuerpo);
        when(http.send(any(), any())).thenReturn(resp);
    }

    private HttpRequest capturarPeticion() throws Exception {
        ArgumentCaptor<HttpRequest> cap = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(cap.capture(), any());
        return cap.getValue();
    }

    private void verificarSinPeticiones() throws Exception {
        verify(http, after(300).never()).send(any(), any());
    }

    private void verificarLogsSinIp() {
        assertThat(logs.list).allSatisfy(e -> assertThat(e.getFormattedMessage()).doesNotContain(IP_QA));
    }
}
