package com.hotclick.service.fondo;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClienteQuitaFondoTest {

    private HttpServer srv;
    private final AtomicReference<String> modeloPedido = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String modeloRespuesta = "u2net";
    private volatile String tipo = "image/png";
    private volatile long demoraMs = 0;
    private final byte[] png = {(byte) 0x89, 'P', 'N', 'G'};

    @BeforeEach
    void arrancar() throws IOException {
        srv = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        srv.createContext("/quitar-fondo", ex -> {
            modeloPedido.set(ex.getRequestHeaders().getFirst("X-Modelo"));
            ex.getRequestBody().readAllBytes();
            if (demoraMs > 0) {
                try {
                    Thread.sleep(demoraMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            ex.getResponseHeaders().add("Content-Type", tipo);
            ex.getResponseHeaders().add("X-Modelo", modeloRespuesta);
            ex.sendResponseHeaders(status, png.length);
            try (OutputStream o = ex.getResponseBody()) {
                o.write(png);
            }
        });
        srv.createContext("/salud", ex -> {
            ex.getResponseHeaders().add("X-Modelo", modeloRespuesta);
            ex.sendResponseHeaders(200, -1);
            ex.close();
        });
        srv.start();
    }

    @AfterEach
    void parar() {
        srv.stop(0);
    }

    private ClienteQuitaFondo cliente(Duration timeout) {
        return new ClienteQuitaFondo("http://127.0.0.1:" + srv.getAddress().getPort(), "u2net", timeout);
    }

    @Test
    void mandaElModeloExplicitoYDevuelveElPng() {
        byte[] r = cliente(Duration.ofSeconds(5)).quitarFondo(new byte[]{1, 2, 3});
        assertThat(r).isEqualTo(png);
        assertThat(modeloPedido.get()).isEqualTo("u2net");
    }

    @Test
    void siElServicioUsaOtroModeloSeRechaza() {
        modeloRespuesta = "bria-rmbg";
        assertThatThrownBy(() -> cliente(Duration.ofSeconds(5)).quitarFondo(new byte[]{1}))
            .isInstanceOf(ClienteQuitaFondo.ServicioNoDisponibleException.class);
        assertThat(cliente(Duration.ofSeconds(5)).disponible()).isFalse();
    }

    @Test
    void errorDelServicioORespuestaQueNoEsPngSeRechazan() {
        status = 500;
        assertThatThrownBy(() -> cliente(Duration.ofSeconds(5)).quitarFondo(new byte[]{1}))
            .isInstanceOf(ClienteQuitaFondo.ServicioNoDisponibleException.class);
        status = 200;
        tipo = "text/html";
        assertThatThrownBy(() -> cliente(Duration.ofSeconds(5)).quitarFondo(new byte[]{1}))
            .isInstanceOf(ClienteQuitaFondo.ServicioNoDisponibleException.class);
    }

    @Test
    void servicioLentoDaTimeout() {
        demoraMs = 1500;
        assertThatThrownBy(() -> cliente(Duration.ofMillis(300)).quitarFondo(new byte[]{1}))
            .isInstanceOf(ClienteQuitaFondo.ServicioNoDisponibleException.class);
    }

    @Test
    void servicioCaidoNoRompeNada() {
        ClienteQuitaFondo c = new ClienteQuitaFondo("http://127.0.0.1:1", "u2net", Duration.ofSeconds(1));
        assertThat(c.disponible()).isFalse();
        assertThatThrownBy(() -> c.quitarFondo(new byte[]{1}))
            .isInstanceOf(ClienteQuitaFondo.ServicioNoDisponibleException.class);
    }

    @Test
    void saludConElModeloCorrecto() {
        assertThat(cliente(Duration.ofSeconds(5)).disponible()).isTrue();
    }

    @Test
    void noAceptaModelosFueraDeLaListaNiUrlsRaras() {
        assertThatThrownBy(() -> new ClienteQuitaFondo("http://hotclick-fondo:7000", "bria-rmbg", Duration.ofSeconds(1)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClienteQuitaFondo("http://hotclick-fondo:7000", null, Duration.ofSeconds(1)))
            .isInstanceOf(IllegalArgumentException.class);
        for (String mala : new String[]{"", "file:///etc/passwd", "ftp://x", "http://u:p@hotclick-fondo:7000",
            "http://hotclick-fondo:7000/otra", "http://hotclick-fondo:7000?x=1", "hotclick-fondo:7000"}) {
            assertThatThrownBy(() -> ClienteQuitaFondo.validarBase(mala)).as(mala)
                .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(ClienteQuitaFondo.validarBase("http://hotclick-fondo:7000").getHost()).isEqualTo("hotclick-fondo");
    }
}
