package com.hotclick.service.apariencia;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Fondo de la tienda: se reduce a 2000 px por lado antes de guardarlo")
class FondoTiendaReductorTest {

    private static MockMultipartFile archivo(String nombre, int tipo, int ancho, int alto, String formato) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(ancho, alto, tipo), formato, out);
        return new MockMultipartFile("file", nombre, "image/" + formato, out.toByteArray());
    }

    private static BufferedImage leer(MultipartFile f) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(f.getBytes()));
    }

    @Test
    @DisplayName("Un PNG de 4000x1000 sale de 2000x500 y sigue siendo PNG")
    void reduceElLadoMayor() throws Exception {
        MultipartFile r = FondoTiendaReductor.reducir(archivo("a.png", BufferedImage.TYPE_INT_RGB, 4000, 1000, "png"));
        BufferedImage img = leer(r);
        assertThat(img.getWidth()).isEqualTo(2000);
        assertThat(img.getHeight()).isEqualTo(500);
        assertThat(r.getOriginalFilename()).endsWith(".png");
    }

    @Test
    @DisplayName("Un JPG de 1000x3000 sale de 667x2000 y sigue siendo JPG")
    void reduceJpgVertical() throws Exception {
        MultipartFile r = FondoTiendaReductor.reducir(archivo("a.jpg", BufferedImage.TYPE_INT_RGB, 1000, 3000, "jpg"));
        BufferedImage img = leer(r);
        assertThat(img.getHeight()).isEqualTo(2000);
        assertThat(img.getWidth()).isBetween(666, 667);
        assertThat(r.getOriginalFilename()).endsWith(".jpg");
    }

    @Test
    @DisplayName("Una imagen de 2000 px o menos se entrega igual, sin tocarla")
    void noTocaLasPequenas() throws Exception {
        MockMultipartFile f = archivo("a.png", BufferedImage.TYPE_INT_RGB, 2000, 800, "png");
        assertThat(FondoTiendaReductor.reducir(f)).isSameAs(f);
    }
}
