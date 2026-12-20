package com.hotclick.service.storage;

import java.awt.image.BufferedImage;

/**
 * Comparación gruesa de dos imágenes (cuadrícula de 16x16 promediada) para comprobar que una miniatura que sube el
 * navegador es de verdad una versión reducida de la foto grande ya publicada (y moderada), no otra imagen.
 *
 * <p>No es un control criptográfico: detecta el reemplazo de una foto por otra distinta, no un retoque fino de una
 * zona pequeña. El residual se documenta en {@code docs/security/amenazas-activas.md}.
 */
public final class ParecidoImagen {

    static final int GRILLA = 16;
    /** Diferencia media por canal (0-255) tolerada entre las firmas. */
    static final double TOPE_MEDIA = 18.0;
    /** Diferencia máxima por canal tolerada en un solo bloque. */
    static final double TOPE_BLOQUE = 70.0;
    /** Diferencia relativa tolerada entre las proporciones ancho/alto. */
    static final double TOPE_PROPORCION = 0.04;

    private ParecidoImagen() {}

    public static boolean parecidas(BufferedImage a, BufferedImage b) {
        if (a == null || b == null || a.getWidth() < 1 || a.getHeight() < 1 || b.getWidth() < 1 || b.getHeight() < 1) {
            return false;
        }
        double ra = (double) a.getWidth() / a.getHeight();
        double rb = (double) b.getWidth() / b.getHeight();
        if (Math.abs(ra - rb) / ra > TOPE_PROPORCION) return false;
        double[] fa = firma(a);
        double[] fb = firma(b);
        double suma = 0;
        for (int i = 0; i < fa.length; i++) {
            double d = Math.abs(fa[i] - fb[i]);
            if (d > TOPE_BLOQUE) return false;
            suma += d;
        }
        return suma / fa.length <= TOPE_MEDIA;
    }

    /** RGB medio de cada bloque de la cuadrícula; la transparencia se compone sobre blanco. */
    static double[] firma(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        double[] out = new double[GRILLA * GRILLA * 3];
        for (int by = 0; by < GRILLA; by++) {
            int y0 = by * h / GRILLA;
            int y1 = Math.max(y0 + 1, (by + 1) * h / GRILLA);
            int pasoY = Math.max(1, (y1 - y0) / 8);
            for (int bx = 0; bx < GRILLA; bx++) {
                int x0 = bx * w / GRILLA;
                int x1 = Math.max(x0 + 1, (bx + 1) * w / GRILLA);
                int pasoX = Math.max(1, (x1 - x0) / 8);
                double r = 0;
                double g = 0;
                double bl = 0;
                int n = 0;
                for (int y = y0; y < y1 && y < h; y += pasoY) {
                    for (int x = x0; x < x1 && x < w; x += pasoX) {
                        int p = img.getRGB(x, y);
                        double alfa = ((p >>> 24) & 0xFF) / 255.0;
                        r += ((p >> 16) & 0xFF) * alfa + 255 * (1 - alfa);
                        g += ((p >> 8) & 0xFF) * alfa + 255 * (1 - alfa);
                        bl += (p & 0xFF) * alfa + 255 * (1 - alfa);
                        n++;
                    }
                }
                int o = (by * GRILLA + bx) * 3;
                n = Math.max(n, 1);
                out[o] = r / n;
                out[o + 1] = g / n;
                out[o + 2] = bl / n;
            }
        }
        return out;
    }
}
