package com.hotclick.service.apariencia;

import com.hotclick.service.storage.StorageImageValidator;
import com.hotclick.service.storage.StorageUrlHelper;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Reduce el fondo a {@link #MAX_LADO_PX} por lado antes de guardarlo, para que el servidor no decodifique originales de
 * 6000 px en cada pedido de la tienda. Corre después de {@link FondoTiendaValidador} (la imagen ya es válida y pequeña de
 * cabecera). JPG y PNG conservan su formato; un WebP grande sale como JPG (o PNG si tiene transparencia) porque Java no
 * escribe WebP. Si no se puede reducir, se sube el archivo original: la subida normal vuelve a validarlo.
 */
final class FondoTiendaReductor {

    static final int MAX_LADO_PX = 2000;

    private FondoTiendaReductor() { }

    static MultipartFile reducir(MultipartFile file) throws IOException {
        String ext = StorageUrlHelper.obtenerExtension(file.getOriginalFilename());
        byte[] original = file.getBytes();
        BufferedImage img;
        try {
            img = StorageImageValidator.conPermisoDeDecodificacion(() -> ImageIO.read(new ByteArrayInputStream(original)));
        } catch (IOException | RuntimeException e) {
            return file;
        } catch (Exception e) {
            throw new IOException(e);
        }
        if (img == null || Math.max(img.getWidth(), img.getHeight()) <= MAX_LADO_PX) return file;

        double escala = (double) MAX_LADO_PX / Math.max(img.getWidth(), img.getHeight());
        int ancho = Math.max(1, (int) Math.round(img.getWidth() * escala));
        int alto = Math.max(1, (int) Math.round(img.getHeight() * escala));
        boolean alfa = img.getColorModel().hasAlpha();
        String formato = (alfa || "png".equals(ext)) ? "png" : "jpg";
        BufferedImage destino = new BufferedImage(ancho, alto, alfa ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = destino.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(img, 0, 0, ancho, alto, null);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(destino, formato, out)) return file;
        return new Reducido(out.toByteArray(), "fondo." + formato, "png".equals(formato) ? "image/png" : "image/jpeg");
    }

    private static final class Reducido implements MultipartFile {
        private final byte[] bytes;
        private final String nombre;
        private final String tipo;

        Reducido(byte[] bytes, String nombre, String tipo) {
            this.bytes = bytes;
            this.nombre = nombre;
            this.tipo = tipo;
        }

        @Override public String getName() { return "file"; }
        @Override public String getOriginalFilename() { return nombre; }
        @Override public String getContentType() { return tipo; }
        @Override public boolean isEmpty() { return bytes.length == 0; }
        @Override public long getSize() { return bytes.length; }
        @Override public byte[] getBytes() { return bytes; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        @Override public void transferTo(File dest) throws IOException { Files.write(dest.toPath(), bytes); }
        @Override public void transferTo(Path dest) throws IOException { Files.write(dest, bytes); }
    }
}
