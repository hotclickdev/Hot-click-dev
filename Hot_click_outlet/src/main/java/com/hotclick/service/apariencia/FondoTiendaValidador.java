package com.hotclick.service.apariencia;

import com.hotclick.service.storage.StorageImageValidator;
import com.hotclick.service.storage.StorageUrlHelper;
import com.hotclick.service.storage.WebpInspector;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Set;

/**
 * Reglas del fondo de la tienda, más estrictas que las de las demás imágenes: solo JPG, PNG o WebP por contenido real,
 * hasta 5 MB y 6000 px por lado. Solo lee la cabecera, no decodifica píxeles. La re-codificación y el borrado de
 * metadatos los hace después la subida normal ({@link StorageImageValidator#normalizar}).
 */
final class FondoTiendaValidador {

    static final long MAX_BYTES = 5L * 1024 * 1024;
    static final int MAX_LADO_PX = 6000;
    static final String MSG_VACIO = "Elegí una imagen para el fondo.";
    static final String MSG_PESO = "La imagen de fondo no puede superar 5 MB.";
    static final String MSG_FORMATO = "El fondo tiene que ser una imagen JPG, PNG o WebP.";
    static final String MSG_LADO = "La imagen de fondo no puede medir más de 6000 píxeles por lado.";

    private static final Set<String> EXTENSIONES = Set.of("jpg", "jpeg", "png", "webp");
    private static final StorageImageValidator VALIDADOR = new StorageImageValidator();

    private FondoTiendaValidador() { }

    static void validar(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException(MSG_VACIO);
        if (file.getSize() > MAX_BYTES) throw new IllegalArgumentException(MSG_PESO);
        String ext = StorageUrlHelper.obtenerExtension(file.getOriginalFilename());
        if (!EXTENSIONES.contains(ext)) throw new IllegalArgumentException(MSG_FORMATO);
        // Compara los magic bytes con la extensión: un archivo renombrado no pasa.
        byte[] bytes = VALIDADOR.validarArchivo(file);
        VALIDADOR.verificarDimensiones(bytes);
        if (ladoMayor(bytes, ext) > MAX_LADO_PX) throw new IllegalArgumentException(MSG_LADO);
    }

    private static int ladoMayor(byte[] bytes, String ext) throws IOException {
        if ("webp".equals(ext)) {
            WebpInspector.Info info = WebpInspector.inspeccionar(bytes);
            return Math.max(info.ancho(), info.alto());
        }
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> lectores = ImageIO.getImageReaders(in);
            if (!lectores.hasNext()) throw new IllegalArgumentException(MSG_FORMATO);
            ImageReader lector = lectores.next();
            try {
                lector.setInput(in, true, true);
                return Math.max(lector.getWidth(0), lector.getHeight(0));
            } finally {
                lector.dispose();
            }
        }
    }
}
