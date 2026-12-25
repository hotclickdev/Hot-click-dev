package com.hotclick.service.moderacion;

import com.hotclick.service.storage.StorageImageValidator;
import net.coobird.thumbnailator.Thumbnails;

import javax.imageio.ImageIO;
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

    /** JPEG sin metadatos, lado mayor ≤ {@code ladoMax} (sin ampliar), calidad {@code calidad}. */
    public static byte[] limpiar(byte[] bytes, int ladoMax, double calidad) throws Exception {
        VALIDADOR.verificarDimensiones(bytes);
        return StorageImageValidator.conPermisoDeDecodificacion(() -> {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img == null) throw new IOException("formato no analizable");
            var builder = Thumbnails.of(img);
            if (img.getWidth() > ladoMax || img.getHeight() > ladoMax) builder.size(ladoMax, ladoMax);
            else builder.scale(1.0);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            builder.imageType(BufferedImage.TYPE_INT_RGB).outputFormat("jpg").outputQuality(calidad).toOutputStream(out);
            return out.toByteArray();
        });
    }
}
