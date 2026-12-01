package com.hotclick.service.moderacion;

import com.hotclick.model.ImagenModerada;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class AnalizadorImagenTest {

    private static final java.util.concurrent.Executor HILOS = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor();

    static byte[] png(int w, int h) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB), "png", out);
        return out.toByteArray();
    }

    /** Proveedor de prueba que guarda lo que recibió y responde lo indicado. */
    static ProveedorModeracionImagen fijo(String nombre, ResultadoProveedor r, AtomicReference<byte[]> recibido, long demoraMs) {
        return new ProveedorModeracionImagen() {
            public String nombre() { return nombre; }
            public boolean configurado() { return true; }
            public ResultadoProveedor analizar(byte[] jpeg) {
                if (recibido != null) recibido.set(jpeg);
                try { new java.util.concurrent.CountDownLatch(1).await(demoraMs, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                return r;
            }
        };
    }

    @Test
    @DisplayName("solo sale una versión reducida (≤ 768 px, JPEG) y la segura se aprueba")
    void reduceYApruebaa() throws Exception {
        AtomicReference<byte[]> recibido = new AtomicReference<>();
        var limpio = new ResultadoProveedor("claude", true, true, Map.of("sexual", 0.0), "");
        AnalizadorImagen a = new AnalizadorImagen(List.of(fijo("claude", limpio, recibido, 0)), 0.9, 0.4, HILOS);

        var v = a.analizar(png(2000, 1000), 5000);

        assertThat(v.estado()).isEqualTo(ImagenModerada.APROBADA);
        BufferedImage enviada = ImageIO.read(new ByteArrayInputStream(recibido.get()));
        assertThat(Math.max(enviada.getWidth(), enviada.getHeight())).isLessThanOrEqualTo(768);
        assertThat(recibido.get()[0]).isEqualTo((byte) 0xFF); // JPEG (FF D8)
        assertThat(recibido.get()[1]).isEqualTo((byte) 0xD8);
        assertThat(v.puntajesJson()).contains("claude");
    }

    @Test
    @DisplayName("archivo que no se puede decodificar → PENDIENTE_REVISION, sin llamar a nadie")
    void noDecodificable() {
        AtomicReference<byte[]> recibido = new AtomicReference<>();
        AnalizadorImagen a = new AnalizadorImagen(List.of(fijo("claude",
            new ResultadoProveedor("claude", true, true, Map.of(), ""), recibido, 0)), 0.9, 0.4, HILOS);
        var v = a.analizar("no soy una imagen".getBytes(), 1000);
        assertThat(v.estado()).isEqualTo(ImagenModerada.PENDIENTE_REVISION);
        assertThat(recibido.get()).isNull();
    }

    @Test
    @DisplayName("proveedor lento (timeout) → PENDIENTE_REVISION (fail-closed)")
    void timeout() throws Exception {
        var limpio = new ResultadoProveedor("claude", true, true, Map.of("sexual", 0.0), "");
        AnalizadorImagen a = new AnalizadorImagen(List.of(fijo("claude", limpio, null, 3000)), 0.9, 0.4, HILOS);
        var v = a.analizar(png(50, 50), 200);
        assertThat(v.estado()).isEqualTo(ImagenModerada.PENDIENTE_REVISION);
        assertThat(v.latenciaMs()).isLessThan(2500);
    }
}
