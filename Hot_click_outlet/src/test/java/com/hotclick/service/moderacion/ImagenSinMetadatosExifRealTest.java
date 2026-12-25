package com.hotclick.service.moderacion;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/** EXIF real (TIFF/IFD con GPS y Orientation), orientación aplicada y transparencia sobre blanco. */
class ImagenSinMetadatosExifRealTest {

    private static BufferedImage leer(byte[] b) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(b));
    }

    @Test
    void exifRealConGpsSeQuita() throws Exception {
        byte[] original = JpegConExifParaPruebas.jpeg(1200, 900, 6);
        assertTrue(JpegConExifParaPruebas.contieneExifOGps(original), "el fixture debe traer EXIF y GPS reales");
        byte[] limpia = ImagenSinMetadatos.limpiar(original, 1568, 0.85);
        assertFalse(JpegConExifParaPruebas.contieneExifOGps(limpia));
    }

    @Test
    void orientacion6SeAplicaAntesDeDescartarla() throws Exception {
        byte[] limpia = ImagenSinMetadatos.limpiar(JpegConExifParaPruebas.jpeg(1200, 900, 6), 1568, 0.85);
        BufferedImage r = leer(limpia);
        assertEquals(900, r.getWidth());
        assertEquals(1200, r.getHeight());
    }

    @Test
    void sinOrientacionNoGira() throws Exception {
        BufferedImage r = leer(ImagenSinMetadatos.limpiar(JpegConExifParaPruebas.jpeg(1200, 900, 1), 1568, 0.85));
        assertEquals(1200, r.getWidth());
        assertEquals(900, r.getHeight());
    }

    @Test
    void pngTransparenteSaleSobreBlancoNoNegro() throws Exception {
        BufferedImage png = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB); // todo transparente
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(png, "png", out);
        BufferedImage r = leer(ImagenSinMetadatos.limpiar(out.toByteArray(), 1568, 0.85));
        int rgb = r.getRGB(50, 50);
        assertTrue(((rgb >> 16) & 0xFF) > 240 && ((rgb >> 8) & 0xFF) > 240 && (rgb & 0xFF) > 240, "fondo blanco");
    }
}
