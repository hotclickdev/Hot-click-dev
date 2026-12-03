package com.hotclick.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Hallazgo 4 (auditoría 2026-12-01): el scraper de precios no puede alcanzar la red interna. */
@DisplayName("Hallazgo 4 | ScrapingClient sin SSRF")
class ScrapingClientSsrfTest {

    private final ScrapingClient client = new ScrapingClient();

    @ParameterizedTest
    @ValueSource(strings = {
        "http://127.0.0.1/", "http://localhost/", "http://10.0.0.1/?amazon", "http://172.16.0.5/",
        "http://192.168.1.1/", "http://169.254.169.254/latest/meta-data/", "http://169.254.169.254/opc/v2/instance/",
        "http://169.254.0.2/", "http://100.64.0.1/", "http://[::1]/", "http://[fd00::1]/", "http://0.0.0.0/",
        "http://2130706433/", "file:///etc/passwd", "ftp://93.184.216.34/", "gopher://93.184.216.34/",
        "http://93.184.216.34:8080/", "https://93.184.216.34:22/", "http://user@93.184.216.34/"
    })
    @DisplayName("destinos internos, esquemas y puertos no estándar se bloquean sin conectar")
    void bloqueaSinConectar(String url) throws Exception {
        assertThat(client.ejecutarSeguro(url, "t", Map.of(), 1000, true)).isNull();
        assertThat(client.fetchBody(url, "t", 1000)).isNull();
        assertThat(client.fetchDocument(url, "t", Map.of(), 1000)).isNull();
    }

    @Test
    @DisplayName("una redirección a la metadata de la nube o a la red interna se rechaza")
    void redireccionInternaRechazada() {
        URI base = URI.create("https://93.184.216.34/producto");
        assertThatThrownBy(() -> ScrapingClient.siguienteSalto(base, "http://169.254.169.254/latest/meta-data/"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ScrapingClient.siguienteSalto(base, "http://10.0.0.8:8080/admin"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ScrapingClient.siguienteSalto(base, "file:///etc/passwd"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ScrapingClient.siguienteSalto(base, null))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("una redirección relativa dentro del mismo sitio público se permite")
    void redireccionRelativaPublica() {
        URI base = URI.create("https://93.184.216.34/producto");
        assertThat(ScrapingClient.siguienteSalto(base, "/otra").toString()).isEqualTo("https://93.184.216.34/otra");
    }

    @Test
    @DisplayName("hay topes de tamaño, tiempo y saltos")
    void topes() {
        assertThat(ScrapingClient.MAX_BYTES).isLessThanOrEqualTo(5 * 1024 * 1024);
        assertThat(ScrapingClient.TIMEOUT_MAX_MS).isLessThanOrEqualTo(15_000);
        assertThat(ScrapingClient.MAX_REDIRECCIONES).isLessThanOrEqualTo(3);
    }
}
