package com.hotclick.service.moderacion;

import com.hotclick.service.storage.StorageImageValidator;
import net.coobird.thumbnailator.Thumbnails;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Re-codifica una foto a JPEG sin metadatos (EXIF, GPS, miniatura embebida, perfil) antes de enviarla a un
 * proveedor externo de IA. Al decodificar a píxeles y escribir de nuevo, nada de lo demás sobrevive.
 * Mismo tope anti-bomba y semáforo de decodificación que las subidas. Si no se puede leer, lanza: quien llama
 * no debe mandar los bytes originales (fail-closed).
 */
public final class ImagenSinMetadatos {

    private static final StorageImageValidator VALIDADOR = new StorageImageValidator();

    private ImagenSinMetadatos() {}

    /**
     * JPEG sin metadatos, lado mayor ≤ {@code ladoMax} (sin ampliar), calidad {@code calidad}. Aplica la orientación
     * EXIF antes de descartarla (la foto de celular sale derecha) y aplana la transparencia sobre blanco.
     *
     * @throws com.hotclick.exception.ImagenOcupadaException si el semáforo de decodificación está ocupado (→ 503)
     * @throws IllegalArgumentException si no se puede leer, o falta memoria para decodificarla
     */
    public static byte[] limpiar(byte[] bytes, int ladoMax, double calidad) throws Exception {
        VALIDADOR.verificarDimensiones(bytes);
        try {
            return StorageImageValidator.conPermisoDeDecodificacion(() -> {
                // Desde el stream Thumbnailator aplica la orientación EXIF (con BufferedImage no lo hace).
                BufferedImage img = Thumbnails.of(new ByteArrayInputStream(bytes)).scale(1.0).asBufferedImage();
                if (img == null) throw new IOException("formato no analizable");
                if (img.getColorModel().hasAlpha()) img = sobreBlanco(img);
                var builder = Thumbnails.of(img);
                if (img.getWidth() > ladoMax || img.getHeight() > ladoMax) builder.size(ladoMax, ladoMax);
                else builder.scale(1.0);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                builder.imageType(BufferedImage.TYPE_INT_RGB).outputFormat("jpg").outputQuality(calidad).toOutputStream(out);
                return out.toByteArray();
            });
        } catch (OutOfMemoryError e) {
            throw new IllegalArgumentException(StorageImageValidator.MSG_NO_PROCESABLE, e);
        }
    }

    private static BufferedImage sobreBlanco(BufferedImage img) {
        BufferedImage plano = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = plano.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, plano.getWidth(), plano.getHeight());
            g.drawImage(img, 0, 0, null);
        } finally {
            g.dispose();
        }
        return plano;
    }
}
