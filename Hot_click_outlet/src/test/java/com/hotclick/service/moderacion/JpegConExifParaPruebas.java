package com.hotclick.service.moderacion;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Ayuda de pruebas: JPEG con un segmento APP1 "Exif" que lleva marcas GPS. */
public final class JpegConExifParaPruebas {
    public static final String GPS = "GPSLatitude9.93GPSLongitude-84.08";

    private JpegConExifParaPruebas() {}

    public static byte[] jpeg(int ancho, int alto) throws Exception {
        BufferedImage img = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < ancho; x++) for (int y = 0; y < alto; y++) img.setRGB(x, y, (x * 31 + y * 17) & 0xFFFFFF);
        ByteArrayOutputStream base = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", base);
        byte[] j = base.toByteArray();
        byte[] carga = ("Exif\0\0" + GPS).getBytes(StandardCharsets.ISO_8859_1);
        int len = carga.length + 2;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(j, 0, 2);
        out.write(0xFF); out.write(0xE1);
        out.write(len >> 8); out.write(len & 0xFF);
        out.write(carga);
        out.write(j, 2, j.length - 2);
        return out.toByteArray();
    }

    public static boolean limpioDeExifYGps(String base64) {
        String t = new String(Base64.getDecoder().decode(base64), StandardCharsets.ISO_8859_1);
        return !t.contains("Exif") && !t.contains("GPSLatitude");
    }
}
