package com.hotclick.service.fondo;

import com.hotclick.exception.ImagenOcupadaException;
import com.hotclick.service.storage.StorageImageValidator;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.concurrent.Semaphore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ComposicionFondoBlancoTest {

    private static byte[] png(BufferedImage img) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private static BufferedImage leer(byte[] b) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(b));
    }

    @Test
    void loTransparenteQuedaBlancoYElProductoSeConserva() throws IOException {
        BufferedImage recorte = new BufferedImage(40, 20, BufferedImage.TYPE_INT_ARGB);
        for (int x = 20; x < 40; x++) for (int y = 0; y < 20; y++) recorte.setRGB(x, y, 0xFF0000FF); // azul opaco
        byte[] jpg = ComposicionFondoBlanco.componerSobreBlanco(png(recorte), 1024);

        assertThat(jpg[0] & 0xFF).isEqualTo(0xFF);
        assertThat(jpg[1] & 0xFF).isEqualTo(0xD8); // JPEG
        BufferedImage out = leer(jpg);
        assertThat(out.getWidth()).isEqualTo(40);
        int fondo = out.getRGB(5, 10);
        assertThat((fondo >> 16) & 0xFF).isGreaterThan(245);
        assertThat((fondo >> 8) & 0xFF).isGreaterThan(245);
        assertThat(fondo & 0xFF).isGreaterThan(245);
        int producto = out.getRGB(30, 10);
        assertThat(producto & 0xFF).isGreaterThan(200);
        assertThat((producto >> 16) & 0xFF).isLessThan(60);
    }

    @Test
    void laEntradaSeAchicaAlLadoMaximo() throws IOException {
        BufferedImage grande = new BufferedImage(3000, 1500, BufferedImage.TYPE_INT_RGB);
        BufferedImage out = leer(ComposicionFondoBlanco.prepararEntrada(png(grande), 1024));
        assertThat(out.getWidth()).isEqualTo(1024);
        assertThat(out.getHeight()).isEqualTo(512);
    }

    @Test
    void unaImagenChicaNoSeAgranda() throws IOException {
        BufferedImage chica = new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB);
        BufferedImage out = leer(ComposicionFondoBlanco.prepararEntrada(png(chica), 1024));
        assertThat(out.getWidth()).isEqualTo(300);
    }

    @Test
    void unaRespuestaQueNoEsImagenSeRechaza() {
        assertThatThrownBy(() -> ComposicionFondoBlanco.componerSobreBlanco("hola".getBytes(), 1024))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void sinPermisoDeDecodificacionLanzaImagenOcupada() throws Exception {
        byte[] foto = png(new BufferedImage(50, 50, BufferedImage.TYPE_INT_RGB));
        Semaphore semaforo = semaforoGlobal();
        int permisos = StorageImageValidator.PERMISOS_DECODIFICACION;
        semaforo.acquire(permisos);
        try {
            assertThatThrownBy(() -> ComposicionFondoBlanco.prepararEntrada(foto, 1024))
                .isInstanceOf(ImagenOcupadaException.class);
        } finally {
            semaforo.release(permisos);
        }
        assertThat(leer(ComposicionFondoBlanco.prepararEntrada(foto, 1024)).getWidth()).isEqualTo(50);
        assertThat(semaforo.availablePermits()).isEqualTo(permisos);
    }

    private static Semaphore semaforoGlobal() throws Exception {
        java.lang.reflect.Field f = StorageImageValidator.class.getDeclaredField("DECODIFICACIONES");
        f.setAccessible(true);
        return (Semaphore) f.get(null);
    }
}
