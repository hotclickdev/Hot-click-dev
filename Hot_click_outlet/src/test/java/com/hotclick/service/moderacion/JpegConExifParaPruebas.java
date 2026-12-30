package com.hotclick.service.moderacion;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

/** Ayuda de pruebas: JPEG con un APP1 EXIF real (TIFF/IFD) con Orientation y un IFD de GPS con GPSLatitude. */
public final class JpegConExifParaPruebas {
    /** Los 24 bytes del GPSLatitude (9/1, 55/1, 48/1) tal como van en el IFD. */
    private static final byte[] LATITUD = datosLatitud();

    private JpegConExifParaPruebas() {}

    private static byte[] datosLatitud() {
        ByteBuffer b = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(9).putInt(1).putInt(55).putInt(1).putInt(48).putInt(1);
        return b.array();
    }

    private static byte[] tiff(int orientacion) {
        ByteBuffer b = ByteBuffer.allocate(92).order(ByteOrder.LITTLE_ENDIAN);
        b.put((byte) 'I').put((byte) 'I').putShort((short) 42).putInt(8);
        // IFD0 @8: Orientation + GPSInfo → IFD GPS @38
        b.putShort((short) 2);
        b.putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) orientacion).putShort((short) 0);
        b.putShort((short) 0x8825).putShort((short) 4).putInt(1).putInt(38);
        b.putInt(0);
        // IFD GPS @38: GPSLatitudeRef "N" + GPSLatitude → datos @68
        b.putShort((short) 2);
        b.putShort((short) 1).putShort((short) 2).putInt(2).put((byte) 'N').put((byte) 0).putShort((short) 0);
        b.putShort((short) 2).putShort((short) 5).putInt(3).putInt(68);
        b.putInt(0);
        b.put(LATITUD);
        return b.array();
    }

    public static byte[] jpeg(int ancho, int alto) throws Exception {
        return jpeg(ancho, alto, 1);
    }

    public static byte[] jpeg(int ancho, int alto, int orientacion) throws Exception {
        BufferedImage img = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < ancho; x++) for (int y = 0; y < alto; y++) img.setRGB(x, y, (x * 31 + y * 17) & 0xFFFFFF);
        ByteArrayOutputStream base = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", base);
        byte[] j = base.toByteArray();
        byte[] carga = concat("Exif\0\0".getBytes(StandardCharsets.ISO_8859_1), tiff(orientacion));
        int len = carga.length + 2;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(j, 0, 2);
        out.write(0xFF); out.write(0xE1);
        out.write(len >> 8); out.write(len & 0xFF);
        out.write(carga);
        out.write(j, 2, j.length - 2);
        return out.toByteArray();
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] r = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    public static boolean contieneExifOGps(byte[] datos) {
        if (new String(datos, StandardCharsets.ISO_8859_1).contains("Exif")) return true;
        for (int i = 0; i + LATITUD.length <= datos.length; i++) {
            if (Arrays.equals(Arrays.copyOfRange(datos, i, i + LATITUD.length), LATITUD)) return true;
        }
        return false;
    }

    public static boolean limpioDeExifYGps(String base64) {
        return !contieneExifOGps(Base64.getDecoder().decode(base64));
    }
}
