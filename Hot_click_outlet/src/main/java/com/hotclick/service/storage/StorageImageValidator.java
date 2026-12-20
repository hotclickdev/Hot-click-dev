package com.hotclick.service.storage;

import com.hotclick.exception.ImagenOcupadaException;
import net.coobird.thumbnailator.Thumbnails;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.awt.image.BufferedImage;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Validación de magic bytes y re-encode de imágenes.
 * Re-codifica JPG/PNG/GIF y limpia WebP (ver {@link #normalizar}).
 */
public class StorageImageValidator {

    private static final Logger log = LoggerFactory.getLogger(StorageImageValidator.class);

    /** FULL-01: tope de lado y de megapíxeles antes de decodificar (una bomba de 20000×20000 pide ~1.6 GB). */
    public static final int MAX_LADO_PX = 12_000;
    public static final long MAX_PIXELES = 40_000_000L;
    public static final String MSG_DEMASIADO_GRANDE =
        "La imagen es demasiado grande (máximo 40 megapíxeles y 12000 px por lado)";
    public static final String MSG_NO_PROCESABLE = "No se pudo procesar la imagen. Probá con otra foto en JPG o PNG.";

    /**
     * R1: presupuesto de memoria del raster decodificado, estimado por header
     * (ancho × alto × bytes por píxel). Un PNG RGBA de 16 bits de 40 MP pediría ~320 MB.
     */
    public static final long MAX_BYTES_DECODIFICADOS = 100L * 1024 * 1024;
    /** Si el lector no informa el tipo de píxel se asume el peor caso (RGBA de 16 bits). */
    static final int BYTES_POR_PIXEL_DESCONOCIDO = 8;

    /**
     * R1: tope global de decodificaciones simultáneas (uploads y resize de /api/img). Sin esto,
     * 3 o 4 requests paralelas de imágenes grandes pero válidas agotan el heap.
     */
    public static final int PERMISOS_DECODIFICACION = 2;
    static final long ESPERA_PERMISO_MS = 2_000;
    static final Semaphore DECODIFICACIONES = new Semaphore(PERMISOS_DECODIFICACION, true);

    /** Funcion que decodifica; se corre con un permiso del semáforo global. */
    @FunctionalInterface
    public interface Decodificacion<T> {
        T ejecutar() throws Exception;
    }

    /**
     * Corre {@code decodificacion} con un permiso del semáforo global y lo libera siempre.
     *
     * @throws ImagenOcupadaException si no hay permiso libre en {@link #ESPERA_PERMISO_MS} (→ 503).
     */
    public static <T> T conPermisoDeDecodificacion(Decodificacion<T> decodificacion) throws Exception {
        boolean permiso;
        try {
            permiso = DECODIFICACIONES.tryAcquire(ESPERA_PERMISO_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ImagenOcupadaException();
        }
        if (!permiso) {
            log.warn("[sanitize] sin permiso de decodificación ({} en uso) — 503", PERMISOS_DECODIFICACION);
            throw new ImagenOcupadaException();
        }
        try {
            return decodificacion.ejecutar();
        } finally {
            DECODIFICACIONES.release();
        }
    }

    public byte[] validarArchivo(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("El archivo está vacío");
        if (file.getSize() > 10 * 1024 * 1024) throw new IllegalArgumentException("La imagen no puede superar 10 MB");

        String ct = file.getContentType();
        if (ct != null && !ct.isBlank()
                && !ct.startsWith("image/")
                && !ct.equals("application/octet-stream")) {
            throw new IllegalArgumentException("Solo se permiten imágenes (JPG, PNG, WebP, GIF, AVIF)");
        }

        String ext = StorageUrlHelper.obtenerExtension(file.getOriginalFilename());
        if (!StorageUrlHelper.ALLOWED_EXTENSIONS.containsKey(ext))
            throw new IllegalArgumentException("Formato no permitido. Usá JPG, PNG, WebP, GIF o AVIF");

        byte[] bytes = file.getBytes();
        if (!tienesMagicBytesValidos(ext, bytes))
            throw new IllegalArgumentException("El contenido del archivo no coincide con su extensión");

        return bytes;
    }

    public boolean tienesMagicBytesValidos(String ext, byte[] bytes) {
        if (bytes.length < 4) return false;
        return switch (ext) {
            case "jpg", "jpeg" -> esJpeg(bytes);
            case "png" -> esPng(bytes);
            case "gif" -> esGif(bytes);
            case "webp" -> esWebp(bytes);
            case "avif" -> esAvif(bytes);
            default -> true;
        };
    }

    /** True si el contenido es JPEG, PNG, GIF o WebP, sin confiar en el Content-Type. */
    public boolean esImagenPorContenido(byte[] bytes) {
        return bytes != null && (esJpeg(bytes) || esPng(bytes) || esGif(bytes) || esWebp(bytes));
    }

    /**
     * ISO-BMFF: bytes 4..7 = "ftyp" y la marca "avif"/"avis" como major brand (8..11) o entre las
     * compatibles del mismo box ftyp (algunos encoders ponen "mif1" como major).
     */
    static boolean esAvif(byte[] b) {
        if (b == null || b.length < 12) return false;
        if (b[4] != 'f' || b[5] != 't' || b[6] != 'y' || b[7] != 'p') return false;
        long tam = ((b[0] & 0xFFL) << 24) | ((b[1] & 0xFFL) << 16) | ((b[2] & 0xFFL) << 8) | (b[3] & 0xFFL);
        int fin = (int) Math.min(Math.max(tam, 12), Math.min(b.length, 256));
        for (int i = 8; i + 4 <= fin; i += 4) {
            if (i == 12) continue; // minor_version
            if (b[i] == 'a' && b[i + 1] == 'v' && b[i + 2] == 'i' && (b[i + 3] == 'f' || b[i + 3] == 's')) return true;
        }
        return false;
    }

    private static boolean esJpeg(byte[] bytes) {
        return bytes.length >= 3
            && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF;
    }

    private static boolean esPng(byte[] bytes) {
        return bytes.length >= 4
            && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47;
    }

    private static boolean esGif(byte[] bytes) {
        return bytes.length >= 4
            && bytes[0] == 0x47 && bytes[1] == 0x49 && bytes[2] == 0x46 && bytes[3] == 0x38;
    }

    private static boolean esWebp(byte[] bytes) {
        return bytes.length >= 12
            && bytes[0] == 0x52 && bytes[1] == 0x49 && bytes[2] == 0x46 && bytes[3] == 0x46
            && bytes[8] == 0x57 && bytes[9] == 0x45 && bytes[10] == 0x42 && bytes[11] == 0x50;
    }

    /**
     * FULL-01: lee solo el header (ancho y alto) con {@link ImageReader}, sin decodificar los
     * píxeles, y rechaza imágenes por encima de {@link #MAX_LADO_PX} o {@link #MAX_PIXELES}.
     * Si ImageIO no tiene lector para el formato (WebP/AVIF sin plugin), tampoco lo decodifica
     * nadie en el backend, así que no hay nada que acotar.
     *
     * @throws IllegalArgumentException si la imagen supera el tope o el header no se puede leer.
     */
    public void verificarDimensiones(byte[] bytes) {
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                long ancho = reader.getWidth(0);
                long alto = reader.getHeight(0);
                if (ancho <= 0 || alto <= 0) throw new IllegalArgumentException(MSG_NO_PROCESABLE);
                if (ancho > MAX_LADO_PX || alto > MAX_LADO_PX || ancho * alto > MAX_PIXELES) {
                    log.warn("[sanitize] imagen rechazada por tamaño {}x{}", ancho, alto);
                    throw new IllegalArgumentException(MSG_DEMASIADO_GRANDE);
                }
                long bytesEstimados = ancho * alto * bytesPorPixel(reader);
                if (bytesEstimados > MAX_BYTES_DECODIFICADOS) {
                    log.warn("[sanitize] imagen rechazada por memoria estimada {}x{} ≈ {} MB",
                        ancho, alto, bytesEstimados / (1024 * 1024));
                    throw new IllegalArgumentException(MSG_DEMASIADO_GRANDE);
                }
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            if (e instanceof IllegalArgumentException iae) throw iae;
            throw new IllegalArgumentException(MSG_NO_PROCESABLE, e);
        }
    }

    /** Bytes por píxel del raster nativo según el header; peor caso si no se puede saber. */
    static int bytesPorPixel(ImageReader reader) {
        try {
            ImageTypeSpecifier tipo = reader.getRawImageType(0);
            if (tipo == null) return BYTES_POR_PIXEL_DESCONOCIDO;
            int bits = 0;
            for (int b : tipo.getSampleModel(1, 1).getSampleSize()) bits += b;
            return bits <= 0 ? BYTES_POR_PIXEL_DESCONOCIDO : Math.max(1, (bits + 7) / 8);
        } catch (IOException | RuntimeException e) {
            return BYTES_POR_PIXEL_DESCONOCIDO;
        }
    }

    /** Formato final de una imagen ya limpia: bytes re-codificados y la extensión que les corresponde. */
    public record ImagenLimpia(byte[] bytes, String extension) {
        public String contentType() {
            return StorageUrlHelper.ALLOWED_EXTENSIONS.get(extension);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof ImagenLimpia(byte[] b, String e)
                && java.util.Arrays.equals(bytes, b) && java.util.Objects.equals(extension, e);
        }

        @Override
        public int hashCode() {
            return 31 * java.util.Arrays.hashCode(bytes) + java.util.Objects.hashCode(extension);
        }

        @Override
        public String toString() {
            return "ImagenLimpia[bytes=" + (bytes == null ? 0 : bytes.length) + " B, extension=" + extension + "]";
        }
    }

    public static final String MSG_AVIF = "No se aceptan imágenes AVIF. Subí la foto en JPG, PNG o WebP.";
    private static final Set<String> RECODIFICABLES = Set.of("jpg", "jpeg", "png", "gif", "webp");
    private static final float CALIDAD_JPEG_CONVERTIDA = 0.9f;

    static {
        // En el jar de Spring Boot el registro de ImageIO puede inicializarse sin ver los plugins de los jars
        // anidados (lector WebP de TwelveMonkeys). Se registran de forma explícita una vez.
        ImageIO.scanForPlugins();
    }

    /**
     * Re-codifica SIEMPRE la imagen, en todos los formatos aceptados: nunca se guarda el original. Se pierden
     * EXIF (incluido GPS), XMP, IPTC, comentarios y cualquier payload pegado (polyglots).
     * <ul>
     *   <li>JPG/JPEG → JPEG; PNG → PNG.</li>
     *   <li>GIF → PNG estático con el primer cuadro. No se guardan animaciones: lo publicado es justo el cuadro
     *       que analiza el filtro de imágenes.</li>
     *   <li>WebP estático → se conserva como WebP: se valida el contenedor y se reconstruye sin EXIF/XMP
     *       ({@link WebpInspector}), sin decodificar. WebP animado → primer cuadro, a PNG si tiene transparencia o a
     *       JPEG si no (no hay escritor WebP fiable en Java).</li>
     *   <li>AVIF → se rechaza: el backend no lo decodifica de forma fiable y guardarlo crudo dejaría los metadatos.</li>
     * </ul>
     *
     * <p>Antes de decodificar se verifica el tamaño por header ({@link #verificarDimensiones}). Sin fail-open:
     * si no se puede decodificar (incluido un {@link OutOfMemoryError}) → {@link IllegalArgumentException} (400).
     * La decodificación corre con un permiso del semáforo global; sin permiso → {@link ImagenOcupadaException} (503).
     */
    public ImagenLimpia normalizar(byte[] bytes, String ext) {
        String e = ext == null ? "" : ext.toLowerCase(Locale.ROOT).trim();
        if ("avif".equals(e)) throw new IllegalArgumentException(MSG_AVIF);
        if (!RECODIFICABLES.contains(e)) throw new IllegalArgumentException("Formato no permitido. Usá JPG, PNG, WebP o GIF");
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("El archivo está vacío");
        if ("webp".equals(e)) {
            // WebP estático: no hay escritor WebP en Java, así que se acepta tal cual tras verificar el contenedor
            // (firma, chunks, dimensiones) y se reconstruye sin EXIF, XMP ni chunks desconocidos. Sin decodificar.
            WebpInspector.Info info = WebpInspector.inspeccionar(bytes);
            if (!info.animado()) {
                byte[] limpio = WebpInspector.limpiar(bytes);
                verificarDecodificacionWebp(limpio, info);
                return new ImagenLimpia(limpio, "webp");
            }
            // Animado: sigue el camino de siempre (primer cuadro a PNG/JPEG).
        }
        verificarDimensiones(bytes);
        try {
            return conPermisoDeDecodificacion(() -> recodificar(bytes, e));
        } catch (ImagenOcupadaException ex) {
            throw ex;
        } catch (OutOfMemoryError ex) {
            log.warn("[sanitize] OutOfMemoryError al re-encodear imagen .{} — se rechaza", e);
            throw new IllegalArgumentException(MSG_NO_PROCESABLE);
        } catch (Exception ex) {
            log.warn("[sanitize] No se pudo re-encodear imagen .{}: {} — se rechaza", e, ex.getMessage());
            throw new IllegalArgumentException(MSG_NO_PROCESABLE, ex);
        }
    }

    /**
     * Un WebP estático se guarda sin re-codificar, así que antes se decodifica una vez (mismo camino y semáforo que el
     * analizador de imágenes) y se exige que se pueda leer y que sus dimensiones coincidan con las de la cabecera.
     * Un archivo que el lector no decodifica o cuyo tamaño real no es el declarado se rechaza (400).
     */
    static void verificarDecodificacionWebp(byte[] webp, WebpInspector.Info info) {
        try {
            BufferedImage img = conPermisoDeDecodificacion(() -> ImageIO.read(new ByteArrayInputStream(webp)));
            if (img == null || img.getWidth() != info.ancho() || img.getHeight() != info.alto()) {
                throw new IllegalArgumentException(MSG_NO_PROCESABLE);
            }
        } catch (ImagenOcupadaException | IllegalArgumentException ex) {
            throw ex;
        } catch (OutOfMemoryError ex) {
            throw new IllegalArgumentException(MSG_NO_PROCESABLE);
        } catch (Exception ex) {
            log.warn("[sanitize] WebP no decodificable: {}", ex.getClass().getSimpleName());
            throw new IllegalArgumentException(MSG_NO_PROCESABLE, ex);
        }
    }

    /**
     * Solo los bytes de {@link #normalizar}. Ojo: con GIF y WebP el formato cambia; para guardar, usá
     * {@link #normalizar} y la extensión que devuelve.
     */
    public byte[] sanitizarImagen(byte[] bytes, String ext) {
        return normalizar(bytes, ext).bytes();
    }

    private static ImagenLimpia recodificar(byte[] bytes, String ext) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if ("jpg".equals(ext) || "jpeg".equals(ext) || "png".equals(ext)) {
            // Desde el stream, como antes: Thumbnailator aplica la orientación EXIF y la descarta al escribir.
            Thumbnails.of(new ByteArrayInputStream(bytes)).scale(1.0)
                .outputFormat("png".equals(ext) ? "png" : "jpeg").toOutputStream(out);
            return new ImagenLimpia(out.toByteArray(), ext);
        }
        BufferedImage cuadro = primerCuadro(bytes);
        if ("gif".equals(ext) || cuadro.getColorModel().hasAlpha()) {
            Thumbnails.of(cuadro).scale(1.0).imageType(BufferedImage.TYPE_INT_ARGB).outputFormat("png").toOutputStream(out);
            return new ImagenLimpia(out.toByteArray(), "png");
        }
        Thumbnails.of(cuadro).scale(1.0).imageType(BufferedImage.TYPE_INT_RGB).outputFormat("jpeg")
            .outputQuality(CALIDAD_JPEG_CONVERTIDA).toOutputStream(out);
        return new ImagenLimpia(out.toByteArray(), "jpg");
    }

    /** Solo el cuadro 0 (GIF o WebP animado): los demás cuadros nunca se decodifican ni se guardan. */
    private static BufferedImage primerCuadro(byte[] bytes) throws IOException {
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw new IOException("formato sin lector");
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                BufferedImage img = reader.read(0);
                if (img == null) throw new IOException("imagen vacía");
                return img;
            } finally {
                reader.dispose();
            }
        }
    }
}
