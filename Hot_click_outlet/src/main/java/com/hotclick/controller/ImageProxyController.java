package com.hotclick.controller;

import com.hotclick.exception.ImagenOcupadaException;
import com.hotclick.service.storage.StorageImageValidator;
import com.hotclick.service.storage.StorageUrlHelper;
import net.coobird.thumbnailator.Thumbnails;
import net.coobird.thumbnailator.geometry.Positions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@RestController
@RequestMapping("/api/img")
public class ImageProxyController {

    private static final Logger log = LoggerFactory.getLogger(ImageProxyController.class);
    private static final StorageImageValidator IMAGE_VALIDATOR = new StorageImageValidator();
    /** Tope de lo que se baja del bucket: los uploads son de 10 MB como máximo. */
    static final int MAX_BYTES_ORIGEN = 15 * 1024 * 1024;
    /** Las keys llevan UUID: el contenido de una URL no cambia nunca. */
    static final String CACHE_INMUTABLE = "public, max-age=31536000, immutable";
    /**
     * Tope de descargas simultáneas al bucket. Acota cuántos cuerpos se leen a la vez, no la memoria total:
     * el cupo se suelta al terminar la descarga y los bytes siguen vivos mientras se redimensionan y envían.
     */
    static final int DESCARGAS_SIMULTANEAS = 16;
    static final long ESPERA_DESCARGA_MS = 2_000;
    /** Plazo total para leer el cuerpo: el timeout del request solo cubre hasta que llegan las cabeceras. */
    static final long PLAZO_CUERPO_MS = 20_000;

    /** Semáforo propio de descargas: no se anida con el de decodificación. */
    Semaphore descargas = new Semaphore(DESCARGAS_SIMULTANEAS, true);
    long esperaDescargaMs = ESPERA_DESCARGA_MS;
    long plazoCuerpoMs = PLAZO_CUERPO_MS;

    @Value("${aws.s3.public-url}")
    private String s3PublicUrl;

    private final HttpClient httpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NEVER)
        .connectTimeout(Duration.ofSeconds(10))
        .build();

    /**
     * Respuesta del bucket: status, content-type y cuerpo ya acotado. Clase y no record: un record
     * con un byte[] compara el arreglo por referencia en equals/hashCode.
     */
    static final class Origen {
        private final int status;
        private final String contentType;
        private final byte[] cuerpo;

        Origen(int status, String contentType, byte[] cuerpo) {
            this.status = status;
            this.contentType = contentType;
            this.cuerpo = cuerpo == null ? new byte[0] : cuerpo;
        }

        int status() { return status; }
        String contentType() { return contentType; }
        byte[] cuerpo() { return cuerpo; }
    }

    /**
     * Proxies and optionally resizes images from S3.
     *
     * @param p  relative path inside the S3 bucket, e.g. "productos/abc.jpg"
     * @param w  target width  in px (optional; rounded up to {@link ImageProxyPaths#ANCHOS})
     * @param h  target height in px (optional; same rounding)
     * @param q  JPEG quality (default 82; snapped down to {@link ImageProxyPaths#CALIDADES})
     */
    @GetMapping
    public ResponseEntity<byte[]> proxy(
            @RequestParam("p") String p,
            @RequestParam(value = "w", required = false) Integer w,
            @RequestParam(value = "h", required = false) Integer h,
            @RequestParam(value = "q", defaultValue = "82") int q) {

        if (!ImageProxyPaths.esSeguro(p)) {
            return ResponseEntity.badRequest().build();
        }

        int width   = ImageProxyPaths.anchoPermitido(w);
        int height  = ImageProxyPaths.anchoPermitido(h);
        int quality = ImageProxyPaths.calidadPermitida(q);

        String cleanPath = p.startsWith("HOT_CLICK/") ? p.substring("HOT_CLICK/".length()) : p;
        if (!ImageProxyPaths.esSeguro(cleanPath)) {
            return ResponseEntity.badRequest().build();
        }
        String imageUrl = StorageUrlHelper.urlPublica(s3PublicUrl, cleanPath);
        if (!ImageProxyPaths.dentroDelBucket(imageUrl, s3PublicUrl)) {
            return ResponseEntity.badRequest().build();
        }

        try {
            boolean permiso;
            try {
                permiso = descargas.tryAcquire(esperaDescargaMs, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ImagenOcupadaException();
            }
            if (!permiso) {
                log.warn("[img-proxy] sin cupo de descarga ({} en uso) — 503", DESCARGAS_SIMULTANEAS);
                throw new ImagenOcupadaException();
            }
            Origen origen;
            try {
                origen = descargar(URI.create(imageUrl));
            } finally {
                descargas.release();
            }
            if (origen.status() != 200) {
                // 404 del bucket se propaga; cualquier otra cosa (403, 5xx, redirect) es 502.
                return ResponseEntity.status(origen.status() == 404 ? 404 : 502).build();
            }

            byte[] imageBytes = origen.cuerpo();
            String contentType = tipoImagen(origen.contentType(), imageBytes);
            if (contentType == null) {
                log.warn("[img-proxy] El objeto {} no es una imagen ({})", cleanPath, origen.contentType());
                return ResponseEntity.status(502).build();
            }

            if ((width > 0 || height > 0) && isResizable(contentType)) {
                imageBytes = resize(imageBytes, width, height, quality);
                contentType = "image/jpeg";
            }

            return ResponseEntity.ok()
                .header("Content-Type", contentType)
                .header("Cache-Control", CACHE_INMUTABLE)
                .header("X-Content-Type-Options", "nosniff")
                .body(imageBytes);

        } catch (IllegalArgumentException e) {
            log.warn("[img-proxy] Imagen rechazada {}: {}", cleanPath, e.getMessage());
            return ResponseEntity.badRequest().build();
        } catch (ImagenOcupadaException e) {
            return ResponseEntity.status(503)
                .header("Retry-After", String.valueOf(ImagenOcupadaException.RETRY_AFTER_SEGUNDOS))
                .build();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("[img-proxy] Interrumpido {}", cleanPath);
            return ResponseEntity.status(502).build();
        } catch (Exception e) {
            log.warn("[img-proxy] Error fetching {}: {}", cleanPath, e.getMessage());
            return ResponseEntity.status(502).build();
        }
    }

    /** Baja el objeto sin seguir redirects y cortando en {@link #MAX_BYTES_ORIGEN}. */
    Origen descargar(URI uri) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder()
            .uri(uri)
            .timeout(Duration.ofSeconds(15))
            .GET()
            .build();
        HttpResponse<InputStream> response = httpClient.send(req, HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = response.body()) {
            if (response.statusCode() != 200) {
                return new Origen(response.statusCode(), null, new byte[0]);
            }
            long declarado = response.headers().firstValueAsLong("content-length").orElse(-1);
            if (declarado > MAX_BYTES_ORIGEN) {
                throw new IllegalArgumentException("Imagen de origen demasiado grande");
            }
            byte[] bytes = leerConPlazo(body);
            if (bytes.length > MAX_BYTES_ORIGEN) {
                throw new IllegalArgumentException("Imagen de origen demasiado grande");
            }
            return new Origen(200, response.headers().firstValue("content-type").orElse(null), bytes);
        }
    }

    /**
     * Lee hasta {@link #MAX_BYTES_ORIGEN} + 1. Si vence {@link #plazoCuerpoMs} cierra el cuerpo, lo que destraba
     * la lectura, y falla: un cuerpo cortado nunca se sirve.
     */
    private byte[] leerConPlazo(InputStream body) throws IOException {
        AtomicBoolean vencido = new AtomicBoolean();
        CompletableFuture<Void> plazo = new CompletableFuture<Void>().orTimeout(plazoCuerpoMs, TimeUnit.MILLISECONDS);
        plazo.exceptionally(e -> {
            vencido.set(true);
            try {
                body.close();
            } catch (IOException cierre) {
                log.warn("[img-proxy] No se pudo cerrar el cuerpo vencido: {}", cierre.getMessage());
            }
            return null;
        });
        try {
            byte[] bytes = body.readNBytes(MAX_BYTES_ORIGEN + 1);
            if (vencido.get()) throw new IOException("Plazo de descarga agotado");
            return bytes;
        } finally {
            plazo.complete(null);
        }
    }

    /**
     * Content-type a devolver, o null si no es una imagen. Nunca se reenvía otra cosa (HTML, SVG,
     * JSON) con el origen del sitio. Un objeto sin tipo o con octet-stream se acepta solo si los
     * magic bytes son de JPEG, PNG, GIF o WebP.
     */
    static String tipoImagen(String declarado, byte[] bytes) {
        if (bytes == null || bytes.length == 0) return null;
        String base = declarado == null ? "" : declarado.toLowerCase(Locale.ROOT).split(";")[0].trim();
        if (StorageUrlHelper.extensionDesdeContentType(base) != null) return base;
        boolean sinTipo = base.isEmpty() || base.equals("application/octet-stream") || base.equals("binary/octet-stream");
        if (sinTipo && IMAGE_VALIDATOR.esImagenPorContenido(bytes)) {
            return tipoPorMagicBytes(bytes);
        }
        return null;
    }

    private static String tipoPorMagicBytes(byte[] b) {
        if ((b[0] & 0xFF) == 0xFF) return "image/jpeg";
        if ((b[0] & 0xFF) == 0x89) return "image/png";
        if (b[0] == 0x47) return "image/gif";
        return "image/webp";
    }

    private boolean isResizable(String contentType) {
        return contentType != null && (
            contentType.contains("jpeg") ||
            contentType.contains("jpg")  ||
            contentType.contains("png")  ||
            contentType.contains("webp") ||
            contentType.contains("gif")
        );
    }

    /** Ancho y alto por header, sin decodificar; null si ImageIO no tiene lector. */
    static int[] dimensiones(byte[] src) {
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(src))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                return new int[] {reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private byte[] resize(byte[] src, int width, int height, int quality) throws Exception {
        // FULL-01: tope de megapíxeles por header antes de decodificar.
        IMAGE_VALIDATOR.verificarDimensiones(src);
        // Nunca agrandar: una foto de 300 px pedida a 800 se sirve a 300 (recomprimida).
        int[] dim = dimensiones(src);
        if (dim != null) {
            if (width > 0) width = Math.min(width, dim[0]);
            if (height > 0) height = Math.min(height, dim[1]);
        }
        var builder = Thumbnails.of(new ByteArrayInputStream(src));

        if (width > 0 && height > 0) {
            builder.size(width, height).crop(Positions.CENTER);
        } else if (width > 0) {
            builder.width(width);
        } else {
            builder.height(height);
        }

        try {
            // R1: mismo tope global de decodificaciones simultáneas que los uploads.
            return StorageImageValidator.conPermisoDeDecodificacion(() -> {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                builder.outputFormat("jpg")
                       .outputQuality(quality / 100.0)
                       .toOutputStream(out);
                return out.toByteArray();
            });
        } catch (OutOfMemoryError e) {
            throw new IllegalArgumentException(StorageImageValidator.MSG_NO_PROCESABLE);
        }
    }
}
