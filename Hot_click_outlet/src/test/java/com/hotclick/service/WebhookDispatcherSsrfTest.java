package com.hotclick.service;

import java.net.InetAddress;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.*;

/**
 * FIX-01 — SSRF protection in WebhookDispatcherService.
 *
 * Validates that validateWebhookUrl() correctly blocks:
 * - Private/loopback IPs
 * - Cloud metadata endpoint
 * - Internal ports
 * - Non-http(s) schemes
 * - Null/blank URLs
 */
@DisplayName("FIX-01 — SSRF: WebhookDispatcherService.validateWebhookUrl()")
class WebhookDispatcherSsrfTest {

    // ── Caso feliz ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("URL pública HTTPS → aceptada sin excepción")
    void publicHttpsUrl_accepted() {
        assertThatNoException().isThrownBy(() ->
            WebhookDispatcherService.validateWebhookUrl("https://webhook.site/abc123"));
    }

    @Test
    @DisplayName("URL pública HTTP → aceptada sin excepción")
    void publicHttpUrl_accepted() {
        assertThatNoException().isThrownBy(() ->
            WebhookDispatcherService.validateWebhookUrl("http://example.com/hook"));
    }

    // ── Casos error: IPs privadas ─────────────────────────────────────────────

    @ParameterizedTest(name = "IP privada {0} → bloqueada")
    @ValueSource(strings = {
        "http://192.168.1.1/admin",
        "http://10.0.0.1/hook",
        "http://172.16.0.1/api",
        "http://172.31.255.255/secret"
    })
    @DisplayName("IPs privadas (RFC 1918) → IllegalArgumentException")
    void privateIp_blocked(String url) {
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl(url))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("privada");
    }

    @Test
    @DisplayName("Loopback 127.0.0.1 → bloqueado")
    void loopback_blocked() {
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl("http://127.0.0.1/hook"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("localhost → bloqueado")
    void localhost_blocked() {
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl("http://localhost:8080/hook"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    // ── Caso error: CGNAT / ULA / multicast ───────────────────────────────────

    @ParameterizedTest(name = "Destino interno {0} → bloqueado")
    @ValueSource(strings = {
        "http://100.64.0.1/hook",           // CGNAT
        "http://100.127.255.255/hook",      // CGNAT borde
        "http://[fc00::1]/hook",            // ULA IPv6
        "http://[fd12:3456::1]/hook",       // ULA IPv6
        "http://[fe80::1]/hook",            // link-local IPv6
        "http://[ff02::1]/hook",            // multicast IPv6
        "http://224.0.0.5/hook",            // multicast IPv4
        "http://239.1.2.3/hook",            // multicast IPv4 (administratively scoped)
        "http://[::127.0.0.1]/hook",        // IPv4-compatible
        "http://[2001:0:5678:9abc:def0:1234:7f00:1]/hook" // Teredo
    })
    @DisplayName("CGNAT, ULA IPv6, multicast y Teredo → IllegalArgumentException")
    void cgnatUlaMulticastTeredo_blocked(String url) {
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl(url))
            .isInstanceOf(IllegalArgumentException.class);
    }

    // ── Resolución mixta (DNS rebinding, extremo a extremo con Resolver) ──────

    @AfterEach
    void restaurar() { WebhookDispatcherService.RESOLVER.set(InetAddress::getAllByName); }

    @Test
    @DisplayName("resolución mixta pública + interna → IllegalArgumentException")
    void mixedResolution_blocked() {
        WebhookDispatcherService.RESOLVER.set(h -> new InetAddress[] {
            InetAddress.getByName("93.184.216.34"),
            InetAddress.getByName("100.64.0.1"),
            InetAddress.getByName("fd00::1")
        });
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl("https://rebind.example.com/hook"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("privada");
    }

    @Test
    @DisplayName("resolución mixta solo pública → aceptada")
    void mixedPublicOnly_accepted() {
        WebhookDispatcherService.RESOLVER.set(h -> new InetAddress[] {
            InetAddress.getByName("93.184.216.34"),
            InetAddress.getByName("104.26.10.229")
        });
        assertThatNoException().isThrownBy(() ->
            WebhookDispatcherService.validateWebhookUrl("https://multi-ns.example.com/hook"));
    }

    @Test
    @DisplayName("Resolver lanza UnknownHostException → IllegalArgumentException")
    void unresolvedHost_blocked() {
        WebhookDispatcherService.RESOLVER.set(h -> { throw new java.net.UnknownHostException(h); });
        assertThatThrownBy(() ->
            WebhookDispatcherService.validateWebhookUrl("https://fantasma.example.com/hook"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("No se pudo resolver el host");
    }

    // ── Caso error: cloud metadata ────────────────────────────────────────────

    @Test
    @DisplayName("169.254.169.254 (AWS metadata) → bloqueado")
    void cloudMetadata_blocked() {
        assertThatThrownBy(() ->
            WebhookDispatcherService.validateWebhookUrl("http://169.254.169.254/latest/meta-data"))
            .isInstanceOf(IllegalArgumentException.class)
            .satisfies(ex -> {
                String msg = ex.getMessage() != null ? ex.getMessage().toLowerCase() : "";
                boolean blocked = msg.contains("privada") || msg.contains("metadata")
                    || msg.contains("cloud") || msg.contains("restringido") || msg.contains("host");
                assertThat(blocked).as("Exception should mention blocked host").isTrue();
            });
    }

    // ── Caso error: puertos internos ──────────────────────────────────────────

    @ParameterizedTest(name = "Puerto {0} → bloqueado")
    @ValueSource(ints = { 22, 3306, 5432, 6379, 9200, 27017 })
    @DisplayName("Puertos internos → IllegalArgumentException")
    void internalPorts_blocked(int port) {
        assertThatThrownBy(() ->
            WebhookDispatcherService.validateWebhookUrl("https://api.ejemplo.com:" + port + "/hook"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Puerto interno restringido");
    }

    // ── Caso error: schemes no permitidos ────────────────────────────────────

    @ParameterizedTest(name = "Scheme {0} → bloqueado")
    @ValueSource(strings = { "file:///etc/passwd", "ftp://server/file", "jdbc:postgresql://host/db" })
    @DisplayName("Schemes no http/https → IllegalArgumentException")
    void nonHttpScheme_blocked(String url) {
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl(url))
            .isInstanceOf(IllegalArgumentException.class)
            .satisfies(ex -> {
                String msg = ex.getMessage() != null ? ex.getMessage() : "";
                boolean blocked = msg.contains("Solo se permiten") || msg.contains("URL inválida")
                    || msg.contains("URL sin host");
                assertThat(blocked).as("scheme '%s' should be blocked", url).isTrue();
            });
    }

    // ── Casos error: bypass de SSRF ───────────────────────────────────────────

    @Test
    @DisplayName("URL con credenciales user:pass@ → bloqueada")
    void userInfo_blocked() {
        assertThatThrownBy(() ->
            WebhookDispatcherService.validateWebhookUrl("https://user:pass@webhook.site/abc123"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("credenciales");
    }

    @Test
    @DisplayName("CGNAT 100.64.0.1 → bloqueado")
    void cgnat_blocked() {
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl("http://100.64.0.1/hook"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("ULA IPv6 fd00::1 → bloqueado")
    void ipv6Ula_blocked() {
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl("http://[fd00::1]/hook"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("IPv4-mapped ::ffff:127.0.0.1 → bloqueado")
    void ipv4MappedLoopback_blocked() {
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl("http://[::ffff:127.0.0.1]/hook"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("0.0.0.1 → bloqueado")
    void unspecifiedRange_blocked() {
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl("http://0.0.0.1/hook"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Multicast 224.0.0.1 → bloqueado")
    void multicast_blocked() {
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl("http://224.0.0.1/hook"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("NAT64 64:ff9b::127.0.0.1 → bloqueado")
    void nat64Loopback_blocked() {
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl("http://[64:ff9b::127.0.0.1]/hook"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("privada");
    }

    @Test
    @DisplayName("6to4 con IPv4 embebida privada → bloqueado")
    void sixToFour_blocked() {
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl("http://[2002:7f00:0001::]/hook"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    // ── Caso error: URL nula o vacía ──────────────────────────────────────────

    @Test
    @DisplayName("URL null → IllegalArgumentException")
    void nullUrl_blocked() {
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl(null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("URL requerida");
    }

    @Test
    @DisplayName("URL vacía → IllegalArgumentException")
    void blankUrl_blocked() {
        assertThatThrownBy(() -> WebhookDispatcherService.validateWebhookUrl("   "))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("URL requerida");
    }
}
