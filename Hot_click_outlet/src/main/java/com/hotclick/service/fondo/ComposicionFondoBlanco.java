package com.hotclick.service.fondo;

import com.hotclick.service.storage.StorageImageValidator;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * Operaciones de imagen del botón "Fondo blanco": achicar la entrada y poner el recorte sobre blanco.
 * Todo en memoria; las imágenes se miden por header antes de decodificar.
 */
public final class ComposicionFondoBlanco {

    /** Calidad del JPG final (el navegador lo vuelve a comprimir al subirlo, ver comprimirParaSubir). */
    static final float CALIDAD_JPG = 0.9f;

    private static final StorageImageValidator VALIDADOR = new StorageImageValidator();

    private ComposicionFondoBlanco() {
    }

    /**
     * Achica la foto para que su lado largo no pase de {@code ladoMax} y la devuelve en PNG (sin pérdida).
     * Si Java no sabe leer el formato (p. ej. WebP), devuelve los bytes tal cual: el servicio de fondo también
     * achica y tiene su propio tope de píxeles.
     *
     * @throws IllegalArgumentException si la imagen es demasiado grande o no se puede leer.
     */
    public static byte[] prepararEntrada(byte[] original, int ladoMax) throws IOException {
        VALIDADOR.verificarDimensiones(original);
        BufferedImage img = decodificar(original);
        if (img == null) return original;
        BufferedImage chica = achicar(img, ladoMax);
        return png(chica);
    }

    /**
     * Pone el recorte (PNG con transparencia) sobre fondo blanco y lo devuelve como JPG.
     *
     * @throws IllegalArgumentException si la respuesta del servicio no es una imagen válida.
     */
    public static byte[] componerSobreBlanco(byte[] recortePng, int ladoMax) throws IOException {
        VALIDADOR.verificarDimensiones(recortePng);
        BufferedImage recorte = decodificar(recortePng);
        if (recorte == null) throw new IllegalArgumentException("El servicio de fondo no devolvió una imagen");
        BufferedImage chica = achicar(recorte, ladoMax);
        BufferedImage salida = new BufferedImage(chica.getWidth(), chica.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = salida.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, salida.getWidth(), salida.getHeight());
            g.drawImage(chica, 0, 0, null);
        } finally {
            g.dispose();
        }
        return jpg(salida, CALIDAD_JPG);
    }

    /** Decodifica con un permiso del semáforo global de {@link StorageImageValidator}. */
    private static BufferedImage decodificar(byte[] bytes) throws IOException {
        try {
            return StorageImageValidator.conPermisoDeDecodificacion(
                () -> ImageIO.read(new ByteArrayInputStream(bytes)));
        } catch (IOException | RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IOException(ex);
        }
    }

    static BufferedImage achicar(BufferedImage img, int ladoMax) {
        int w = img.getWidth();
        int h = img.getHeight();
        int lado = Math.max(w, h);
        if (ladoMax <= 0 || lado <= ladoMax) return img;
        double f = (double) ladoMax / lado;
        int nw = Math.max(1, (int) Math.round(w * f));
        int nh = Math.max(1, (int) Math.round(h * f));
        int tipo = img.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage out = new BufferedImage(nw, nh, tipo);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(img, 0, 0, nw, nh, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static byte[] png(BufferedImage img) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(img, "png", out)) throw new IOException("Sin escritor PNG");
        return out.toByteArray();
    }

    private static byte[] jpg(BufferedImage img, float calidad) throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) throw new IOException("Sin escritor JPEG");
        ImageWriter writer = writers.next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(ios);
            ImageWriteParam p = writer.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(calidad);
            writer.write(null, new IIOImage(img, null, null), p);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
