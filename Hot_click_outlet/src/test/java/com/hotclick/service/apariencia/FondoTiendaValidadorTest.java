package com.hotclick.service.apariencia;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

@DisplayName("Fondo de la tienda: solo JPG, PNG o WebP reales, con tope de peso y de tamaño")
class FondoTiendaValidadorTest {

    private static byte[] imagen(String formato, int ancho, int alto) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB), formato, out);
        return out.toByteArray();
    }

    private static MockMultipartFile archivo(String nombre, String tipo, byte[] bytes) {
        return new MockMultipartFile("file", nombre, tipo, bytes);
    }

    private static void rechaza(MockMultipartFile f, String mensaje) {
        assertThatIllegalArgumentException().isThrownBy(() -> FondoTiendaValidador.validar(f)).withMessage(mensaje);
    }

    @Test
    @DisplayName("Acepta JPG, PNG y WebP reales")
    void aceptaReales() throws IOException {
        byte[] webp;
        try (InputStream in = getClass().getResourceAsStream("/imagenes/foto.webp")) {
            webp = in.readAllBytes();
        }
        assertThatCode(() -> {
            FondoTiendaValidador.validar(archivo("a.jpg", "image/jpeg", imagen("jpg", 20, 10)));
            FondoTiendaValidador.validar(archivo("a.png", "image/png", imagen("png", 20, 10)));
            FondoTiendaValidador.validar(archivo("a.webp", "image/webp", webp));
        }).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Un HTML renombrado a .png y un PNG renombrado a .jpg se rechazan por contenido")
    void rechazaRenombrados() throws IOException {
        String msg = "El contenido del archivo no coincide con su extensión";
        rechaza(archivo("a.png", "image/png", "<html><script>1</script></html>".getBytes(StandardCharsets.UTF_8)), msg);
        rechaza(archivo("a.jpg", "image/jpeg", imagen("png", 20, 10)), msg);
    }

    @Test
    @DisplayName("GIF y SVG no se aceptan como fondo, tampoco un archivo vacío")
    void rechazaOtrosFormatos() throws IOException {
        rechaza(archivo("a.gif", "image/gif", imagen("gif", 20, 10)), FondoTiendaValidador.MSG_FORMATO);
        rechaza(archivo("a.svg", "image/svg+xml", "<svg/>".getBytes(StandardCharsets.UTF_8)), FondoTiendaValidador.MSG_FORMATO);
        rechaza(archivo("a.png", "image/png", new byte[0]), FondoTiendaValidador.MSG_VACIO);
    }

    @Test
    @DisplayName("Más de 5 MB o más de 6000 px por lado se rechazan")
    void rechazaExcesos() throws IOException {
        rechaza(archivo("a.png", "image/png", new byte[(int) FondoTiendaValidador.MAX_BYTES + 1]), FondoTiendaValidador.MSG_PESO);
        rechaza(archivo("a.png", "image/png", imagen("png", FondoTiendaValidador.MAX_LADO_PX + 1, 1)), FondoTiendaValidador.MSG_LADO);
    }
}
