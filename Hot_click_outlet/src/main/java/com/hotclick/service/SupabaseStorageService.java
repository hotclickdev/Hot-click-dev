package com.hotclick.service;

import com.hotclick.exception.IntegracionExternaException;
import com.hotclick.exception.ImagenOcupadaException;
import com.hotclick.service.storage.StorageImageValidator;
import com.hotclick.service.storage.StorageUploadHelper;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.services.s3.S3Client;

import java.io.IOException;

/**
 * Fachada de almacenamiento S3. Delega upload y validación a {@link com.hotclick.service.storage}.
 */
@Service
public class SupabaseStorageService {

    private static final Logger log = LoggerFactory.getLogger(SupabaseStorageService.class);

    private final StorageUploadHelper uploadHelper;
    private final StorageImageValidator validator;

    @Value("${aws.s3.bucket}")
    private String bucket;

    /**
     * Bucket para objetos privados (certificados .p12, XML y fotos D-105, comprobantes SINPE).
     * Vacío = el mismo {@code aws.s3.bucket} (AWS: la privacidad la da la ausencia de ACL pública).
     * En OCI la lectura pública es por bucket, así que lo privado va en un bucket aparte.
     */
    @Value("${aws.s3.private-bucket:}")
    private String privateBucket;

    /** Endpoint S3-compatible (OCI). Definido = proveedor donde la lectura pública es por bucket. */
    @Value("${aws.s3.endpoint:}")
    private String endpoint;

    @Value("${aws.s3.public-url}")
    private String publicUrl;

    public SupabaseStorageService(S3Client s3Client) {
        this(s3Client, "");
    }

    @org.springframework.beans.factory.annotation.Autowired
    public SupabaseStorageService(S3Client s3Client,
                                  @Value("${aws.s3.public-object-acl:}") String publicObjectAclFlag) {
        boolean publicObjectAcl = com.hotclick.config.S3ClientFactory.publicObjectAcl(publicObjectAclFlag);
        this.validator = new StorageImageValidator();
        this.uploadHelper = new StorageUploadHelper(s3Client, this.validator, publicObjectAcl);
    }

    /**
     * Bucket donde viven los objetos privados: el privado si está configurado, si no el general.
     * Fail-closed: con un endpoint S3-compatible (OCI) el bucket general es de lectura pública,
     * así que sin un bucket privado distinto no se sube, lee, borra ni firma nada privado.
     */
    String bucketPrivado() {
        boolean sinPrivado = privateBucket == null || privateBucket.isBlank() || privateBucket.trim().equals(bucket);
        if (!sinPrivado) return privateBucket.trim();
        if (endpoint != null && !endpoint.isBlank()) {
            throw new IllegalStateException("AWS_S3_PRIVATE_BUCKET es obligatorio y distinto de AWS_S3_BUCKET cuando se usa AWS_S3_ENDPOINT");
        }
        return bucket;
    }

    @CircuitBreaker(name = "s3", fallbackMethod = "subirCertificadoFallback")
    @Retry(name = "s3")
    public String subirCertificado(MultipartFile file, Long empresaId) throws IOException {
        return uploadHelper.subirCertificado(file, empresaId, bucketPrivado());
    }

    @CircuitBreaker(name = "s3", fallbackMethod = "subirXmlPrivadoFallback")
    @Retry(name = "s3")
    public String subirXmlPrivado(byte[] xml, String key) {
        return uploadHelper.subirXmlPrivado(xml, key, bucketPrivado());
    }

    @CircuitBreaker(name = "s3", fallbackMethod = "subirImagenPrivadaFallback")
    @Retry(name = "s3")
    public String subirImagenPrivada(MultipartFile file, String key) throws IOException {
        return uploadHelper.subirImagenPrivada(file, key, bucketPrivado());
    }

    /** Borra un objeto privado. Sin reintentos ni fallback: quien llama decide qué hacer si falla. */
    public void eliminarPrivado(String key) {
        uploadHelper.eliminarPrivado(key, bucketPrivado());
    }

    @CircuitBreaker(name = "s3", fallbackMethod = "leerPrivadoFallback")
    @Retry(name = "s3")
    public byte[] leerPrivado(String key) {
        return uploadHelper.leerPrivado(key, bucketPrivado());
    }

    public String subirImagen(MultipartFile file) throws IOException {
        return subirImagen(file, "productos");
    }

    @CircuitBreaker(name = "s3", fallbackMethod = "subirImagenFallback")
    @Retry(name = "s3")
    public String subirImagen(MultipartFile file, String carpeta) throws IOException {
        return uploadHelper.subirImagen(file, carpeta, bucket, publicUrl);
    }

    @CircuitBreaker(name = "s3", fallbackMethod = "subirImagenDescargadaFallback")
    @Retry(name = "s3")
    public String subirImagenDescargada(byte[] bytes, String urlOrigen, String contentTypeHint, String carpeta) throws IOException {
        return uploadHelper.subirImagenDescargada(bytes, urlOrigen, contentTypeHint, carpeta, bucket, publicUrl);
    }

    @CircuitBreaker(name = "s3", fallbackMethod = "subirImagenBytesFallback")
    @Retry(name = "s3")
    public String subirImagenBytes(byte[] bytes, String extension, String carpeta) {
        return uploadHelper.subirImagenBytes(bytes, extension, carpeta, bucket, publicUrl);
    }

    private byte[] validarArchivo(MultipartFile file) throws IOException {
        return validator.validarArchivo(file);
    }

    private String subirImagenDescargadaFallback(byte[] bytes, String urlOrigen, String contentTypeHint, String carpeta, Throwable t) {
        log.error("[s3-circuit] OPEN subirImagenDescargada carpeta={}: {}", carpeta, t.getMessage());
        throw new IntegracionExternaException("s3", IntegracionExternaException.Tipo.IO_ERROR,
            "Servicio de almacenamiento no disponible temporalmente");
    }

    private String subirImagenBytesFallback(byte[] bytes, String extension, String carpeta, Throwable t) {
        log.error("[s3-circuit] OPEN subirImagenBytes carpeta={}: {}", carpeta, t.getMessage());
        throw new IntegracionExternaException("s3", IntegracionExternaException.Tipo.IO_ERROR,
            "Servicio de almacenamiento no disponible temporalmente");
    }

    private String subirCertificadoFallback(MultipartFile file, Long empresaId, Throwable t) {
        log.error("[s3-circuit] OPEN subirCertificado empresa={}: {}", empresaId, t.getMessage());
        throw new IntegracionExternaException("s3", IntegracionExternaException.Tipo.IO_ERROR,
            "Servicio de almacenamiento no disponible temporalmente");
    }

    private String subirXmlPrivadoFallback(byte[] xml, String key, Throwable t) {
        log.error("[s3-circuit] OPEN subirXmlPrivado: {}", t.getMessage());
        throw new IntegracionExternaException("s3", IntegracionExternaException.Tipo.IO_ERROR,
            "Servicio de almacenamiento no disponible temporalmente");
    }

    private String subirImagenPrivadaFallback(MultipartFile file, String key, Throwable t) {
        log.error("[s3-circuit] OPEN subirImagenPrivada: {}", t.getMessage());
        throw new IntegracionExternaException("s3", IntegracionExternaException.Tipo.IO_ERROR,
            "Servicio de almacenamiento no disponible temporalmente");
    }

    private byte[] leerPrivadoFallback(String key, Throwable t) {
        log.error("[s3-circuit] OPEN leerPrivado: {}", t.getMessage());
        throw new IntegracionExternaException("s3", IntegracionExternaException.Tipo.IO_ERROR,
            "Servicio de almacenamiento no disponible temporalmente");
    }

    /**
     * FULL-01: un rechazo de validación (tamaño, formato, imagen no decodificable) no es una
     * falla de S3. Resilience4j elige el fallback con el tipo de excepción más específico, así
     * que estos dos lo devuelven tal cual y el controller responde 400 en vez de "almacenamiento
     * no disponible". Retry y circuit breaker de s3 lo ignoran (application.properties).
     */
    private String subirImagenFallback(MultipartFile file, String carpeta, IllegalArgumentException e) {
        throw e;
    }

    /** R1: sin permiso de decodificación → 503, no "S3 caído". */
    private String subirImagenFallback(MultipartFile file, String carpeta, ImagenOcupadaException e) {
        throw e;
    }

    private String subirImagenDescargadaFallback(byte[] bytes, String urlOrigen, String contentTypeHint, String carpeta,
                                                 ImagenOcupadaException e) {
        throw e;
    }

    // Resilience4j exige que la firma del fallback copie los parámetros del método original más la
    // excepción; los parámetros "no usados" deben quedarse o el fallback no se resuelve (java:S1172).
    @SuppressWarnings("java:S1172")
    private String subirImagenDescargadaFallback(byte[] bytes, String urlOrigen, String contentTypeHint, String carpeta,
                                                 IllegalArgumentException e) {
        throw e;
    }

    /** F2: validación (extensión, magic bytes, tamaño) no es falla de S3: se relanza tal cual → 400, sin log de circuito. */
    // Resilience4j exige que la firma del fallback copie los parámetros del método original más la
    // excepción; los parámetros "no usados" deben quedarse o el fallback no se resuelve (java:S1172).
    @SuppressWarnings("java:S1172")
    private String subirCertificadoFallback(MultipartFile file, Long empresaId, IllegalArgumentException e) {
        throw e;
    }

    // Resilience4j exige que la firma del fallback copie los parámetros del método original más la
    // excepción; los parámetros "no usados" deben quedarse o el fallback no se resuelve (java:S1172).
    @SuppressWarnings("java:S1172")
    private String subirXmlPrivadoFallback(byte[] xml, String key, IllegalArgumentException e) {
        throw e;
    }

    // Resilience4j exige que la firma del fallback copie los parámetros del método original más la
    // excepción; los parámetros "no usados" deben quedarse o el fallback no se resuelve (java:S1172).
    @SuppressWarnings("java:S1172")
    private String subirImagenPrivadaFallback(MultipartFile file, String key, IllegalArgumentException e) {
        throw e;
    }

    // Resilience4j exige que la firma del fallback copie los parámetros del método original más la
    // excepción; los parámetros "no usados" deben quedarse o el fallback no se resuelve (java:S1172).
    @SuppressWarnings("java:S1172")
    private byte[] leerPrivadoFallback(String key, IllegalArgumentException e) {
        throw e;
    }

    // Resilience4j exige que la firma del fallback copie los parámetros del método original más la
    // excepción; los parámetros "no usados" deben quedarse o el fallback no se resuelve (java:S1172).
    @SuppressWarnings("java:S1172")
    private String subirImagenBytesFallback(byte[] bytes, String extension, String carpeta, IllegalArgumentException e) {
        throw e;
    }

    private String subirImagenFallback(MultipartFile file, String carpeta, Throwable t) {
        log.error("[s3-circuit] OPEN subirImagen carpeta={}: {}", carpeta, t.getMessage());
        throw new IntegracionExternaException("s3", IntegracionExternaException.Tipo.IO_ERROR,
            "Servicio de almacenamiento no disponible temporalmente");
    }

    // ── Filtro de imágenes: cuarentena en el bucket privado ────────────────────
    public static final String CARPETA_CUARENTENA = "cuarentena";

    /**
     * Guarda en el bucket privado una imagen que el filtro no aprobó (duda o rechazo). Se re-codifica igual
     * que una subida pública (sin EXIF/GPS/XMP; GIF y WebP pasan a un cuadro estático). Devuelve la clave, no
     * una URL; su extensión es la del formato final.
     */
    public String subirCuarentena(byte[] bytes, String extension) {
        return subirPrivadaLimpia(bytes, extension, CARPETA_CUARENTENA);
    }

    /**
     * Re-codifica y guarda una imagen en el bucket privado, bajo {@code carpeta/UUID.ext}. Devuelve la clave
     * (con la extensión del formato final), no una URL.
     */
    public String subirPrivadaLimpia(byte[] bytes, String extension, String carpeta) {
        if (extension == null || !com.hotclick.service.storage.StorageUrlHelper.ALLOWED_EXTENSIONS.containsKey(extension)) {
            throw new IllegalArgumentException("Formato no permitido: " + extension);
        }
        var limpia = validator.normalizar(bytes, extension);
        String key = carpeta + "/" + java.util.UUID.randomUUID() + "." + limpia.extension();
        return uploadHelper.subirBytesPrivado(limpia.bytes(), key, limpia.extension(), bucketPrivado());
    }

    /**
     * Publica una imagen de cuarentena aprobada por un admin: la copia al bucket público y borra la privada.
     * Los bytes ya se re-codificaron al entrar a cuarentena; el formato real es el de la clave.
     */
    public String publicarDesdeCuarentena(String clave, String extension, String carpeta) {
        byte[] bytes = leerPrivado(clave);
        String extReal = com.hotclick.service.storage.StorageUrlHelper.obtenerExtension(clave);
        String ext = com.hotclick.service.storage.StorageUrlHelper.ALLOWED_EXTENSIONS.containsKey(extReal) ? extReal : extension;
        String url = uploadHelper.subirImagenBytes(bytes, ext, carpeta, bucket, publicUrl);
        try {
            eliminarPrivado(clave);
        } catch (Exception e) {
            log.warn("[cuarentena] no se pudo borrar la copia privada tras publicar: {}", e.getClass().getSimpleName());
        }
        return url;
    }

    /** Clave S3 de una URL de nuestro bucket público; null si la URL es de otro host. */
    public String claveDeUrlPublica(String url) {
        if (url == null || publicUrl == null || publicUrl.isBlank()) return null;
        String base = com.hotclick.service.storage.StorageUrlHelper.sinBarraFinal(publicUrl) + "/";
        if (!url.startsWith(base)) return null;
        String clave = url.substring(base.length());
        int q = clave.indexOf('?');
        if (q >= 0) clave = clave.substring(0, q);
        return clave.isBlank() || clave.contains("..") ? null : clave;
    }

    /** Guarda una miniatura WebP ya validada en el bucket público. */
    public void subirMiniaturaPublica(byte[] bytes, String claveMiniatura) {
        uploadHelper.subirPublicoConClave(bytes, claveMiniatura, "image/webp", bucket);
    }

    /** Prefijo de las URLs públicas del bucket (sin barra final), o vacío si no está configurado. */
    public String prefijoUrlPublica() {
        return publicUrl == null ? "" : com.hotclick.service.storage.StorageUrlHelper.sinBarraFinal(publicUrl);
    }

    /** Lee un objeto del bucket público (re-moderación y vista del admin). Máx. 10 MB. */
    public byte[] leerPublico(String clave) {
        return uploadHelper.leerPrivado(clave, bucket);
    }

    /** Borra un objeto del bucket público. Sin reintentos ni fallback: quien llama decide qué hacer si falla. */
    public void eliminarPublico(String clave) {
        uploadHelper.eliminarPrivado(clave, bucket);
    }

    // ── Videos del espacio de contenido ───────────────────────────────────────
    // Un video que el filtro aprobó vive en el bucket público; uno en duda, en el privado hasta que un admin lo apruebe.

    /**
     * True si hay un bucket privado distinto del público. Sin él, un video "en revisión" quedaría público: el
     * contenido no acepta videos de archivo.
     */
    public boolean bucketPrivadoSeparado() {
        try {
            return !bucketPrivado().equals(bucket);
        } catch (IllegalStateException e) {
            return false;
        }
    }

    public void subirVideoPublico(java.nio.file.Path archivo, String clave, String contentType) {
        uploadHelper.subirArchivo(archivo, clave, contentType, bucket, true);
    }

    public void subirVideoPrivado(java.nio.file.Path archivo, String clave, String contentType) {
        uploadHelper.subirArchivo(archivo, clave, contentType, bucketPrivado(), false);
    }

    public boolean existeVideoPublico(String clave) {
        return uploadHelper.existe(clave, bucket);
    }

    public boolean existeVideoPrivado(String clave) {
        return uploadHelper.existe(clave, bucketPrivado());
    }

    /**
     * Pasa un video aprobado del bucket privado al público y borra la copia privada. {@code tmp} es una ruta que todavía
     * no existe (en una carpeta privada) donde se baja el archivo; se borra siempre al terminar.
     */
    public void publicarVideoPrivado(String clave, String contentType, java.nio.file.Path tmp) throws IOException {
        try {
            uploadHelper.descargarA(clave, bucketPrivado(), tmp);
            uploadHelper.subirArchivo(tmp, clave, contentType, bucket, true);
        } finally {
            java.nio.file.Files.deleteIfExists(tmp);
        }
        try {
            uploadHelper.eliminar(clave, bucketPrivado());
        } catch (Exception e) {
            log.warn("[contenido] no se pudo borrar la copia privada del video tras publicar: {}", e.getClass().getSimpleName());
        }
    }

    public void eliminarVideo(String clave) {
        uploadHelper.eliminar(clave, bucket);
        try {
            uploadHelper.eliminar(clave, bucketPrivado());
        } catch (Exception e) {
            log.debug("[contenido] sin copia privada del video que borrar: {}", e.getClass().getSimpleName());
        }
    }

    /** URL pública de una clave del bucket público. */
    public String urlPublicaDeClave(String clave) {
        return com.hotclick.service.storage.StorageUrlHelper.urlPublica(publicUrl, clave);
    }

    // ── C1: comprobantes SINPE privados ────────────────────────────────────────
    public static final String CARPETA_COMPROBANTES_PRIVADOS = "privado/comprobantes-sinpe";

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private software.amazon.awssdk.services.s3.presigner.S3Presigner s3Presigner;

    /** Sube el comprobante SIN ACL pública y devuelve la clave S3 (no una URL). */
    public String subirComprobantePrivado(MultipartFile file) throws IOException {
        String ext = com.hotclick.service.storage.StorageUrlHelper.obtenerExtension(file.getOriginalFilename());
        return subirImagenPrivada(file, CARPETA_COMPROBANTES_PRIVADOS + "/" + java.util.UUID.randomUUID() + "." + ext);
    }

    /**
     * Clave S3 de un comprobante guardado. Los viejos guardaban la URL pública completa:
     * se le quita el prefijo público. Fail-closed: una URL de otro host da null.
     */
    public String claveDeComprobante(String guardado) {
        if (guardado == null || guardado.isBlank()) return null;
        if (!guardado.startsWith("http://") && !guardado.startsWith("https://")) return guardado;
        String base = publicUrl == null ? "" : com.hotclick.service.storage.StorageUrlHelper.sinBarraFinal(publicUrl) + "/";
        return !base.equals("/") && guardado.startsWith(base) ? guardado.substring(base.length()) : null;
    }

    /** URL firmada GET de duración acotada. Fail-closed si no hay presigner o la clave es inválida. */
    public String urlFirmada(String clave, java.time.Duration duracion) {
        if (s3Presigner == null || clave == null || clave.isBlank() || clave.contains("..") || clave.startsWith("/")) {
            throw new IllegalStateException("No se puede firmar el comprobante");
        }
        var get = software.amazon.awssdk.services.s3.model.GetObjectRequest.builder().bucket(bucketPrivado()).key(clave).build();
        return s3Presigner.presignGetObject(r -> r.signatureDuration(duracion).getObjectRequest(get)).url().toString();
    }
}
