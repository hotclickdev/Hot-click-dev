package com.hotclick.service.moderacion;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** Antes de salir a la IA la foto pierde EXIF/GPS (Ley 8968): sin red, JPEG generado en la prueba. */
class ImagenSinMetadatosTest {

    private static final String GPS = "GPSLatitude9.93GPSLongitude-84.08";

    /** JPEG de 2000x1500 con un segmento APP1 "Exif" (con marcas GPS) justo después del SOI. */
    private static byte[] jpegConExifGps() throws Exception {
        BufferedImage img = new BufferedImage(2000, 1500, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 2000; x++) for (int y = 0; y < 1500; y++) img.setRGB(x, y, (x * 31 + y * 17) & 0xFFFFFF);
        ByteArrayOutputStream base = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", base);
        byte[] j = base.toByteArray();
        byte[] carga = ("Exif\0\0" + GPS).getBytes(StandardCharsets.ISO_8859_1);
        int len = carga.length + 2;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(j, 0, 2);                       // SOI
        out.write(0xFF); out.write(0xE1);         // APP1
        out.write(len >> 8); out.write(len & 0xFF);
        out.write(carga);
        out.write(j, 2, j.length - 2);
        return out.toByteArray();
    }

    private static boolean contiene(byte[] datos, String texto) {
        return new String(datos, StandardCharsets.ISO_8859_1).contains(texto);
    }

    @Test
    void quitaExifYGpsYSigueSiendoImagenValidaReducida() throws Exception {
        byte[] original = jpegConExifGps();
        assertTrue(contiene(original, "Exif"), "la imagen de prueba debe llevar EXIF");
        assertTrue(contiene(original, GPS), "la imagen de prueba debe llevar GPS");

        byte[] limpia = ImagenSinMetadatos.limpiar(original, 768, 0.8);

        assertFalse(contiene(limpia, "Exif"));
        assertFalse(contiene(limpia, "GPSLatitude"));
        assertFalse(contiene(limpia, GPS));
        // ningún segmento APP1 (0xFFE1) tras el SOI
        for (int i = 0; i < limpia.length - 1; i++) {
            assertFalse((limpia[i] & 0xFF) == 0xFF && (limpia[i + 1] & 0xFF) == 0xE1, "no debe haber APP1");
        }
        BufferedImage leida = ImageIO.read(new ByteArrayInputStream(limpia));
        assertNotNull(leida, "sigue siendo una imagen válida");
        assertEquals(768, Math.max(leida.getWidth(), leida.getHeight()));
        assertTrue(limpia.length < original.length, "debe pesar menos");
    }

    @Test
    void reducirDelAnalizadorTambienLimpia() throws Exception {
        byte[] limpia = AnalizadorImagen.reducir(jpegConExifGps());
        assertFalse(contiene(limpia, "Exif"));
        assertFalse(contiene(limpia, GPS));
    }

    @Test
    void siNoEsImagenLanzaYNoDevuelveLosBytesOriginales() {
        assertThrows(Exception.class, () -> ImagenSinMetadatos.limpiar("no soy una imagen".getBytes(), 768, 0.8));
    }
}
