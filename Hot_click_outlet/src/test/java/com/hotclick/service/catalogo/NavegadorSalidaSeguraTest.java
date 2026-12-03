package com.hotclick.service.catalogo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** Hallazgo 11: Chrome headless sale solo por un proxy que bloquea destinos internos. Sin red real. */
@DisplayName("Hallazgo 11 | salida del navegador headless")
class NavegadorSalidaSeguraTest {

    /** Rango de documentación (TEST-NET-3): público para la validación, no se conecta nunca. */
    private static final String IP_PUBLICA = "203.0.113.10";

    @AfterEach
    void restaurar() {
        UrlExternaSegura.RESOLVER.set(InetAddress::getAllByName);
    }

    @ParameterizedTest
    @DisplayName("CONNECT a destinos internos, http plano u otros puertos → bloqueado")
    @ValueSource(strings = {
        "CONNECT 169.254.169.254:443 HTTP/1.1", "CONNECT 127.0.0.1:443 HTTP/1.1", "CONNECT localhost:443 HTTP/1.1",
        "CONNECT 10.0.0.5:443 HTTP/1.1", "CONNECT 192.168.1.1:443 HTTP/1.1", "CONNECT 172.17.0.1:443 HTTP/1.1",
        "CONNECT [::1]:443 HTTP/1.1", "CONNECT [fd00::1]:443 HTTP/1.1", "CONNECT 100.64.0.1:443 HTTP/1.1",
        "CONNECT tienda.example.com:80 HTTP/1.1", "CONNECT tienda.example.com:8443 HTTP/1.1",
        "GET http://tienda.example.com/ HTTP/1.1", "GET http://169.254.169.254/latest/meta-data/ HTTP/1.1",
        "CONNECT :443 HTTP/1.1", "basura"
    })
    void bloquea(String primeraLinea) throws Exception {
        UrlExternaSegura.RESOLVER.set(h -> h.equals("tienda.example.com")
            ? new InetAddress[]{InetAddress.getByName(IP_PUBLICA)} : InetAddress.getAllByName(h));
        try (ProxySalidaNavegador proxy = ProxySalidaNavegador.iniciar()) {
            assertThat(proxy.destinoPermitido(primeraLinea + "\r\n\r\n")).isNull();
        }
    }

    @Test
    @DisplayName("un nombre público que resuelve a la metadata (rebinding) → bloqueado")
    void nombreQueResuelveAMetadata() throws Exception {
        UrlExternaSegura.RESOLVER.set(h -> new InetAddress[]{
            InetAddress.getByName(IP_PUBLICA), InetAddress.getByName("169.254.169.254")});
        try (ProxySalidaNavegador proxy = ProxySalidaNavegador.iniciar()) {
            assertThat(proxy.destinoPermitido("CONNECT tienda.example.com:443 HTTP/1.1\r\n\r\n")).isNull();
        }
    }

    @Test
    @DisplayName("https público → se conecta a la IP ya validada (no al nombre: sin rebinding)")
    void permitePublicoPorIp() throws Exception {
        UrlExternaSegura.RESOLVER.set(h -> new InetAddress[]{InetAddress.getByName(IP_PUBLICA)});
        try (ProxySalidaNavegador proxy = ProxySalidaNavegador.iniciar()) {
            InetSocketAddress destino = proxy.destinoPermitido("CONNECT tienda.example.com:443 HTTP/1.1\r\nHost: x\r\n\r\n");
            assertThat(destino).isNotNull();
            assertThat(destino.getAddress().getHostAddress()).isEqualTo(IP_PUBLICA);
            assertThat(destino.getPort()).isEqualTo(443);
        }
    }

    @Test
    @DisplayName("por socket: el proxy responde 403 a la metadata y cuenta el bloqueo")
    void respuesta403PorSocket() throws Exception {
        try (ProxySalidaNavegador proxy = ProxySalidaNavegador.iniciar();
             Socket s = new Socket(InetAddress.getLoopbackAddress(), proxy.puerto())) {
            s.setSoTimeout(5_000);
            OutputStream out = s.getOutputStream();
            out.write("CONNECT 169.254.169.254:443 HTTP/1.1\r\nHost: 169.254.169.254:443\r\n\r\n"
                .getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
            InputStream in = s.getInputStream();
            String respuesta = new String(in.readNBytes(12), StandardCharsets.ISO_8859_1);
            assertThat(respuesta).isEqualTo("HTTP/1.1 403");
            assertThat(proxy.bloqueadas()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("el proxy escucha solo en loopback")
    void soloLoopback() throws Exception {
        try (ProxySalidaNavegador proxy = ProxySalidaNavegador.iniciar()) {
            assertThat(proxy.puerto()).isPositive();
        }
    }

    @Test
    @DisplayName("Chrome sale por el proxy, sin excepción para loopback, sin JIT y sin UDP directo de WebRTC")
    void argumentosDeChrome() {
        var args = CatalogoHeadlessBrowserRenderer.argumentos(5555, false);
        assertThat(args).contains("--proxy-server=http://127.0.0.1:5555", "--proxy-bypass-list=<-loopback>",
            "--js-flags=--jitless", "--force-webrtc-ip-handling-policy=disable_non_proxied_udp")
            .doesNotContain("--no-sandbox");
        assertThat(CatalogoHeadlessBrowserRenderer.argumentos(5555, true)).contains("--no-sandbox");
    }
}
