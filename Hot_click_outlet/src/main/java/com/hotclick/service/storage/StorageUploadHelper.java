package com.hotclick.service.storage;

import com.hotclick.exception.RecursoNoEncontradoException;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ObjectCannedACL;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Uploads a S3 (certificados privados e imágenes públicas).
 * Toda imagen se re-codifica antes de guardarse ({@link StorageImageValidator#normalizar}).
 */
public class StorageUploadHelper {

    private static final int MAX_FOTO_BYTES = 10 * 1024 * 1024;
    private static final Set<String> FOTOS_COMPRA = Set.of("jpg", "jpeg", "png", "webp");

    private final S3Client s3Client;
    private final StorageImageValidator validator;
    /** false en proveedores sin ACL por objeto (OCI): la lectura pública va por política del bucket. */
    private final boolean publicObjectAcl;

    public StorageUploadHelper(S3Client s3Client, StorageImageValidator validator) {
        this(s3Client, validator, true);
    }

    public StorageUploadHelper(S3Client s3Client, StorageImageValidator validator, boolean publicObjectAcl) {
        this.s3Client = s3Client;
        this.validator = validator;
        this.publicObjectAcl = publicObjectAcl;
    }

    private PutObjectRequest requestPublico(String bucket, String path, String contentType) {
        PutObjectRequest.Builder b = PutObjectRequest.builder().bucket(bucket).key(path).contentType(contentType);
        if (publicObjectAcl) b.acl(ObjectCannedACL.PUBLIC_READ);
        return b.build();
    }

    /**
     * Sube un certificado PKCS#12 al bucket privado de S3.
     * Path: certificados/{empresaId}/{uuid}.p12
     * Devuelve solo el path relativo (sin URL pública — el objeto es privado).
     */
    public String subirCertificado(MultipartFile file, Long empresaId, String bucket) throws IOException {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("El archivo está vacío");
        if (file.getSize() > 5 * 1024 * 1024) throw new IllegalArgumentException("El certificado no puede superar 5 MB");

        String fn = file.getOriginalFilename();
        String original = fn != null ? fn.toLowerCase(Locale.ROOT) : "";
        if (!original.endsWith(".p12") && !original.endsWith(".pfx"))
            throw new IllegalArgumentException("Solo se permiten archivos .p12 o .pfx");

        byte[] bytes = file.getBytes();
        if (bytes.length < 2 || bytes[0] != 0x30)
            throw new IllegalArgumentException("El archivo no es un certificado PKCS#12 válido");

        String path = "certificados/" + empresaId + "/" + UUID.randomUUID() + ".p12";

        s3Client.putObject(
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(path)
                        .contentType("application/x-pkcs12")
                        .build(),
                RequestBody.fromBytes(bytes)
        );

        return path;
    }

    /** XML privado (compras D-105). La clave del objeto la arma el llamador; no es pública. */
    public String subirXmlPrivado(byte[] xml, String key, String bucket) {
        if (xml == null || xml.length == 0) {
            throw new IllegalArgumentException("El XML está vacío");
        }
        if (xml.length > 2 * 1024 * 1024) {
            throw new IllegalArgumentException("El XML no puede superar 2 MB");
        }
        validarClave(key);
        s3Client.putObject(
            PutObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .contentType("application/xml")
                .build(),
            RequestBody.fromBytes(xml)
        );
        return key;
    }

    /** Foto de una compra D-105. Sin ACL pública: solo se lee con la clave guardada en base. */
    public String subirImagenPrivada(MultipartFile file, String key, String bucket) throws IOException {
        validarClave(key);
        byte[] bytes = validator.validarArchivo(file);
        String ext = StorageUrlHelper.obtenerExtension(file.getOriginalFilename());
        if (!FOTOS_COMPRA.contains(ext)) {
            throw new IllegalArgumentException("La foto debe ser JPG, PNG o WebP");
        }
        StorageImageValidator.ImagenLimpia limpia = validator.normalizar(bytes, ext);
        String claveFinal = conExtension(key, limpia.extension());
        s3Client.putObject(
            PutObjectRequest.builder()
                .bucket(bucket)
                .key(claveFinal)
                .contentType(limpia.contentType())
                .build(),
            RequestBody.fromBytes(limpia.bytes())
        );
        return claveFinal;
    }

    /**
     * La re-codificación puede cambiar el formato (WebP → JPG/PNG): la clave pasa a llevar la extensión real
     * para que el Content-Type y el nombre coincidan con los bytes guardados.
     */
    static String conExtension(String key, String extension) {
        String actual = StorageUrlHelper.obtenerExtension(key);
        if (actual.equals(extension) || ("jpeg".equals(actual) && "jpg".equals(extension))) return key;
        int punto = key.lastIndexOf('.');
        int barra = key.lastIndexOf('/');
        String base = punto > barra ? key.substring(0, punto) : key;
        return base + "." + extension;
    }

    /**
     * Bytes de imagen ya validados y re-encodeados por quien llama (cuarentena del filtro de imágenes).
     * Sin ACL pública: solo se lee con la clave guardada en base.
     */
    public String subirBytesPrivado(byte[] bytes, String key, String extension, String bucket) {
        validarClave(key);
        String contentType = StorageUrlHelper.ALLOWED_EXTENSIONS.get(extension);
        if (contentType == null) throw new IllegalArgumentException("Formato no permitido: " + extension);
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_FOTO_BYTES) {
            throw new IllegalArgumentException("La imagen está vacía o supera 10 MB");
        }
        s3Client.putObject(
            PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType).build(),
            RequestBody.fromBytes(bytes)
        );
        return key;
    }

    /** Borra un objeto privado (p. ej. un XML que quedó huérfano tras un conflicto). */
    public void eliminarPrivado(String key, String bucket) {
        validarClave(key);
        s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
    }

    public byte[] leerPrivado(String key, String bucket) {
        validarClave(key);
        try (var objeto = s3Client.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build())) {
            byte[] bytes = objeto.readNBytes(MAX_FOTO_BYTES + 1);
            if (bytes.length > MAX_FOTO_BYTES) {
                throw new IllegalArgumentException("El archivo guardado es demasiado grande");
            }
            return bytes;
        } catch (NoSuchKeyException e) {
            throw new RecursoNoEncontradoException("No se encontró el archivo");
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer el archivo");
        }
    }

    private static void validarClave(String key) {
        if (key == null || key.isBlank() || key.contains("..") || key.startsWith("/")) {
            throw new IllegalArgumentException("La ruta del archivo no es válida");
        }
    }

    public String subirImagen(MultipartFile file, String carpeta, String bucket, String publicUrl) throws IOException {
        byte[] bytes = validator.validarArchivo(file);
        String ext = StorageUrlHelper.obtenerExtension(file.getOriginalFilename());
        StorageImageValidator.ImagenLimpia limpia = validator.normalizar(bytes, ext);
        String path = carpeta + "/" + UUID.randomUUID() + "." + limpia.extension();

        s3Client.putObject(
                requestPublico(bucket, path, limpia.contentType()),
                RequestBody.fromBytes(limpia.bytes())
        );

        return StorageUrlHelper.urlPublica(publicUrl, path);
    }

    /**
     * Sube una imagen descargada de una URL externa (ej. el CDN del sitio de origen en un
     * import de catálogo) — a diferencia de subirImagenBytes(), estos bytes SÍ pasan por la
     * validación completa (magic bytes + re-encode) porque vienen de una fuente no confiable,
     * igual que un upload de usuario. Reubicar la imagen en nuestro S3 evita depender de que
     * el sitio de origen la siga sirviendo y evita que el navegador la bloquee por CSP
     * (img-src solo permite una lista fija de dominios conocidos).
     */
    public String subirImagenDescargada(byte[] bytes, String urlOrigen, String contentTypeHint, String carpeta,
                                        String bucket, String publicUrl) throws IOException {
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("La imagen está vacía");
        if (bytes.length > 10 * 1024 * 1024) throw new IllegalArgumentException("La imagen no puede superar 10 MB");

        String ext = StorageUrlHelper.obtenerExtension(urlOrigen);
        if (!StorageUrlHelper.ALLOWED_EXTENSIONS.containsKey(ext)) ext = StorageUrlHelper.extensionDesdeContentType(contentTypeHint);
        if (ext == null || !StorageUrlHelper.ALLOWED_EXTENSIONS.containsKey(ext))
            throw new IllegalArgumentException("No se pudo determinar el formato de la imagen");
        if (!validator.tienesMagicBytesValidos(ext, bytes))
            throw new IllegalArgumentException("El contenido del archivo no coincide con su extensión");

        StorageImageValidator.ImagenLimpia limpia = validator.normalizar(bytes, ext);
        String path = carpeta + "/" + UUID.randomUUID() + "." + limpia.extension();

        s3Client.putObject(
                requestPublico(bucket, path, limpia.contentType()),
                RequestBody.fromBytes(limpia.bytes())
        );

        return StorageUrlHelper.urlPublica(publicUrl, path);
    }

    /**
     * Sube bytes de imagen generados internamente (ej. páginas de PDF rasterizadas) sin pasar
     * por MultipartFile. A diferencia de subirImagen(), no valida magic bytes ni re-encodea —
     * los bytes ya vienen de un encoder propio (ImageIO/Thumbnailator), no de un upload externo.
     */
    public String subirImagenBytes(byte[] bytes, String extension, String carpeta, String bucket, String publicUrl) {
        String contentType = StorageUrlHelper.ALLOWED_EXTENSIONS.get(extension);
        if (contentType == null) throw new IllegalArgumentException("Formato no permitido: " + extension);

        String path = carpeta + "/" + UUID.randomUUID() + "." + extension;
        s3Client.putObject(
                requestPublico(bucket, path, contentType),
                RequestBody.fromBytes(bytes)
        );

        return StorageUrlHelper.urlPublica(publicUrl, path);
    }

    /**
     * Guarda en el bucket público bytes que ya validó quien llama (miniatura WebP), bajo la clave indicada.
     * La clave sigue la convención de {@link StorageUrlHelper#claveMiniatura}.
     */
    public void subirPublicoConClave(byte[] bytes, String key, String contentType, String bucket) {
        validarClave(key);
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_FOTO_BYTES) {
            throw new IllegalArgumentException("La imagen está vacía o supera 10 MB");
        }
        s3Client.putObject(requestPublico(bucket, key, contentType), RequestBody.fromBytes(bytes));
    }

    // ── Archivos grandes (videos del espacio de contenido) ────────────────────

    /** Sube un archivo del disco tal cual (sin leerlo entero en memoria). Público = con ACL pública si el proveedor la usa. */
    public void subirArchivo(java.nio.file.Path archivo, String key, String contentType, String bucket, boolean publico) {
        validarClave(key);
        PutObjectRequest req = publico
            ? requestPublico(bucket, key, contentType)
            : PutObjectRequest.builder().bucket(bucket).key(key).contentType(contentType).build();
        s3Client.putObject(req, RequestBody.fromFile(archivo));
    }

    /** True si el objeto existe en el bucket. */
    public boolean existe(String key, String bucket) {
        validarClave(key);
        try {
            s3Client.headObject(software.amazon.awssdk.services.s3.model.HeadObjectRequest.builder().bucket(bucket).key(key).build());
            return true;
        } catch (software.amazon.awssdk.services.s3.model.S3Exception e) {
            if (e.statusCode() == 404) return false;
            throw e;
        }
    }

    /** Baja un objeto a un archivo que no existe todavía. */
    public void descargarA(String key, String bucket, java.nio.file.Path destino) {
        validarClave(key);
        s3Client.getObject(GetObjectRequest.builder().bucket(bucket).key(key).build(),
            software.amazon.awssdk.core.sync.ResponseTransformer.toFile(destino));
    }

    /** Borra un objeto de cualquier bucket. No falla si no existe (S3 borra en silencio). */
    public void eliminar(String key, String bucket) {
        eliminarPrivado(key, bucket);
    }
}
