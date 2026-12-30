package com.hotclick.service.catalogo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetAddress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("P11-01 | import por URL sin SSRF")
class UrlExternaSeguraTest {

    @AfterEach
    void restaurar() { UrlExternaSegura.RESOLVER.set(InetAddress::getAllByName); }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://127.0.0.1/", "https://2130706433/", "https://0x7f000001/", "https://172.30.0.2/",
        "https://10.1.2.3/", "https://192.168.1.1/", "https://169.254.169.254/latest/meta-data/",
        "https://[::1]/", "https://[::ffff:127.0.0.1]/", "https://[fd00::1]/", "https://100.64.0.1/",
        "https://0.0.0.0/", "https://localhost/", "http://example.com/", "file:///etc/passwd",
        "https://example.com:8080/", "https://user@example.com/",
        "https://100.65.1.1/", "https://100.127.255.255/",                    // CGNAT bordes
        "https://[fc00::1]/", "https://[fd12:3456::1]/", "https://[fe80::1]/", // ULA / link-local IPv6
        "https://[ff02::1]/", "https://[ff0e::1]/", "https://224.0.0.5/", "https://239.1.2.3/", // multicast
        "https://[::127.0.0.1]/", "https://[::10.0.0.1]/", "https://[::169.254.169.254]/", // IPv4-compatible
        "https://[2001:0:5678:9abc:def0:1234:7f00:1]/",                       // Teredo
        "https://[::ffff:172.16.0.1]/", "https://[::ffff:100.64.0.1]/"        // IPv4-mapeada interna
    })
    void rechazaDestinosInternosYEsquemas(String url) {
        UrlExternaSegura.RESOLVER.set(h -> h.matches("[a-z.]+") && !h.equals("localhost")
            ? new InetAddress[]{InetAddress.getByName("93.184.216.34")} : InetAddress.getAllByName(h));
        assertThatThrownBy(() -> UrlExternaSegura.validar(url)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("un nombre público que resuelve a IP interna (rebinding/DNS) se rechaza")
    void dnsAInterna() {
        UrlExternaSegura.RESOLVER.set(h -> new InetAddress[]{
            InetAddress.getByName("93.184.216.34"), InetAddress.getByName("169.254.169.254")});
        assertThatThrownBy(() -> UrlExternaSegura.validar("https://tienda.example.com/"))
            .hasMessage(UrlExternaSegura.MSG_NO_PERMITIDA);
    }

    @Test
    @DisplayName("resolución mixta pública + interna (CGNAT/ULA/multicast) se rechaza")
    void dnsMixtoInterno() {
        UrlExternaSegura.RESOLVER.set(h -> new InetAddress[]{
            InetAddress.getByName("93.184.216.34"),
            InetAddress.getByName("100.64.0.1"),
            InetAddress.getByName("fd00::1"),
            InetAddress.getByName("224.0.0.5")});
        assertThatThrownBy(() -> UrlExternaSegura.validar("https://tienda.example.com/"))
            .hasMessage(UrlExternaSegura.MSG_NO_PERMITIDA);
    }

    @Test
    void aceptaHttpsPublico() {
        UrlExternaSegura.RESOLVER.set(h -> new InetAddress[]{InetAddress.getByName("93.184.216.34")});
        assertThat(UrlExternaSegura.validar("https://tienda.example.com/catalogo").getHost())
            .isEqualTo("tienda.example.com");
    }

    @Test
    @DisplayName("la descarga revalida antes de conectar: un salto interno nunca se abre")
    void descargaRevalida() {
        assertThatThrownBy(() -> UrlExternaSegura.descargar("https://127.0.0.1/", 1024, 1000, "t"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Hallazgo 4 | validarWeb acepta http/https públicos en puertos estándar")
    void validarWebAceptaPublico() {
        UrlExternaSegura.RESOLVER.set(h -> new InetAddress[]{InetAddress.getByName("93.184.216.34")});
        assertThat(UrlExternaSegura.validarWeb("http://tienda.example.com/x").getScheme()).isEqualTo("http");
        assertThat(UrlExternaSegura.validarWeb("https://tienda.example.com/x").getScheme()).isEqualTo("https");
        assertThat(UrlExternaSegura.validarWeb("http://tienda.example.com:80/x").getHost()).isEqualTo("tienda.example.com");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://169.254.169.254/opc/v2/instance/", "http://169.254.0.2/", "http://10.0.0.5/", "http://127.0.0.1/",
        "http://tienda.example.com:8080/", "http://tienda.example.com:443/", "https://tienda.example.com:80/",
        "ftp://tienda.example.com/", "file:///etc/passwd", "http://user@tienda.example.com/"
    })
    @DisplayName("Hallazgo 4 | validarWeb bloquea metadata de OCI, red interna, puertos y esquemas")
    void validarWebRechaza(String url) {
        UrlExternaSegura.RESOLVER.set(h -> h.matches("[a-z.]+")
            ? new InetAddress[]{InetAddress.getByName("93.184.216.34")} : InetAddress.getAllByName(h));
        assertThatThrownBy(() -> UrlExternaSegura.validarWeb(url)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Hallazgo 4 | validarWeb: nombre público que resuelve a la metadata se rechaza")
    void validarWebDnsAMetadata() {
        UrlExternaSegura.RESOLVER.set(h -> new InetAddress[]{InetAddress.getByName("169.254.169.254")});
        assertThatThrownBy(() -> UrlExternaSegura.validarWeb("http://precios.example.com/"))
            .hasMessage(UrlExternaSegura.MSG_NO_PERMITIDA);
    }
}
