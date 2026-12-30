package com.hotclick.service;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.ImagenModerada;
import com.hotclick.model.ImagenModeracionEvento;
import com.hotclick.repository.ImagenModeracionEventoRepository;
import com.hotclick.repository.ImagenModeradaRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.moderacion.AnalizadorImagen;
import com.hotclick.service.moderacion.AvisoModeracionAdmin;
import com.hotclick.service.moderacion.ContextoModeracion;
import com.hotclick.service.moderacion.ImagenRechazadaException;
import com.hotclick.service.moderacion.PoliticaModeracionImagen;
import com.hotclick.service.storage.StorageImageValidator;
import com.hotclick.service.storage.StorageUrlHelper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * Filtro de imágenes públicas. Toda subida que termina en el bucket público pasa por acá.
 *
 * <p>Modo ({@code hotclick.moderacion.imagenes.modo}):
 * <ul>
 *   <li>{@code off}: no analiza ni registra (como antes).</li>
 *   <li>{@code sombra} (por defecto, MODO PRUEBA): la imagen se publica como siempre; se registra y se analiza
 *       en segundo plano. Nunca bloquea. Sirve para calibrar y llena la cola del admin.</li>
 *   <li>{@code activo} (modo real): se analiza antes de publicar, con tope de tiempo.
 *       Segura → se publica. Duda o servicio caído → queda en el bucket privado (cuarentena) y se devuelve
 *       la URL {@code /api/public/imagenes/{uuid}}, que muestra "en revisión" hasta que un ADMIN la apruebe.
 *       Claramente prohibida → {@link ImagenRechazadaException} (400) y la copia queda en privado como evidencia.</li>
 * </ul>
 * La decisión humana es solo del rol ADMIN.
 */
@Service
public class ImageModerationService {

    private static final Logger log = LoggerFactory.getLogger(ImageModerationService.class);

    public static final String MODO_OFF = "off";
    public static final String MODO_SOMBRA = "sombra";
    public static final String MODO_ACTIVO = "activo";
    /** URL que se entrega mientras una imagen está en cuarentena (modo activo). */
    public static final String RUTA_PUBLICA = "/api/public/imagenes/";
    public static final String ORIGEN_LEGADO = "LEGADO";
    /** Fotos de solicitudes de servicio (sin cuenta): solo bucket privado. */
    public static final String ORIGEN_SOLICITUD = "SOLICITUD";
    /** Fotos del espacio de contenido de las tiendas: siempre modo activo y política v3 (ver {@link #modoEfectivo}). */
    public static final String ORIGEN_CONTENIDO = "CONTENIDO";
    /** Carpeta de las fotos del espacio de contenido en el bucket público. */
    public static final String CARPETA_CONTENIDO = "contenido";
    private static final java.util.Set<String> ORIGENES_PRIVADOS = java.util.Set.of(ORIGEN_SOLICITUD);
    private static final String ACTOR_SISTEMA = "sistema";

    private static final StorageImageValidator VALIDADOR = new StorageImageValidator();

    private final AnalizadorImagen analizador;
    private final SupabaseStorageService storage;
    private final ImagenModeradaRepository repo;
    private final ImagenModeracionEventoRepository eventos;
    private final CompanyScope companyScope;
    private final Executor executor;
    private final AvisoModeracionAdmin aviso;

    @Value("${hotclick.moderacion.imagenes.modo:sombra}")
    String modo = MODO_SOMBRA;

    @Value("${hotclick.moderacion.imagenes.timeout-ms:6000}")
    long timeoutActivoMs = 6000;

    @Value("${hotclick.moderacion.imagenes.timeout-sombra-ms:20000}")
    long timeoutSombraMs = 20000;

    @Autowired
    public ImageModerationService(AnalizadorImagen analizador, SupabaseStorageService storage,
                                  ImagenModeradaRepository repo, ImagenModeracionEventoRepository eventos,
                                  CompanyScope companyScope, @Qualifier("taskExecutor") Executor executor,
                                  AvisoModeracionAdmin aviso) {
        this.analizador = analizador;
        this.storage = storage;
        this.repo = repo;
        this.eventos = eventos;
        this.companyScope = companyScope;
        this.executor = executor;
        this.aviso = aviso;
    }

    @PostConstruct
    void avisarEstado() {
        log.info("[moderacion-imagen] modo={} proveedores configurados={}", modo(), analizador.algunoConfigurado());
        if (!MODO_OFF.equals(modo()) && !analizador.algunoConfigurado()) {
            log.warn("[moderacion-imagen] sin ANTHROPIC_API_KEY ni GOOGLE_VISION_API_KEY: toda imagen queda en "
                + "revisión del admin (fail-closed).");
        }
    }

    public String modo() {
        String m = modo == null ? "" : modo.trim().toLowerCase(Locale.ROOT);
        return switch (m) {
            case MODO_OFF, MODO_ACTIVO -> m;
            default -> MODO_SOMBRA;
        };
    }

    /**
     * Modo que aplica a un origen. El contenido de las tiendas es siempre {@code activo}, aunque el modo global siga en
     * {@code sombra} u {@code off}: nada del espacio de contenido se publica sin pasar el filtro. El resto de los
     * orígenes siguen el modo global, sin cambios.
     */
    public String modoEfectivo(String origen) {
        return ORIGEN_CONTENIDO.equals(origen) ? MODO_ACTIVO : modo();
    }

    private static ContextoModeracion contextoDe(String origen, boolean negocioModa) {
        return ORIGEN_CONTENIDO.equals(origen) ? ContextoModeracion.fotoContenido(negocioModa) : ContextoModeracion.GENERAL;
    }

    // ── Subidas ────────────────────────────────────────────────────────────────

    /** Subida desde un formulario (producto, logo, portada, testimonio, inventario). */
    public String subirPublica(MultipartFile file, String carpeta, String origen) throws IOException {
        return subirPublica(file, carpeta, origen, false);
    }

    /**
     * Igual que {@link #subirPublica(MultipartFile, String, String)}; {@code negocioModa} solo importa para el origen
     * {@link #ORIGEN_CONTENIDO} (una persona modelando la prenda solo se acepta en negocios de moda).
     */
    public String subirPublica(MultipartFile file, String carpeta, String origen, boolean negocioModa) throws IOException {
        String modoOrigen = modoEfectivo(origen);
        if (MODO_OFF.equals(modoOrigen)) return storage.subirImagen(file, carpeta);
        if (MODO_SOMBRA.equals(modoOrigen)) {
            String url = storage.subirImagen(file, carpeta);
            registrarSombra(file.getBytes(), StorageUrlHelper.obtenerExtension(file.getOriginalFilename()), carpeta, origen, url);
            return url;
        }
        byte[] bytes = VALIDADOR.validarArchivo(file);
        String ext = StorageUrlHelper.obtenerExtension(file.getOriginalFilename());
        return subirActivo(bytes, ext, carpeta, origen, () -> storage.subirImagen(file, carpeta), contextoDe(origen, negocioModa));
    }

    /** Tope de la miniatura que viaja junto a la foto grande. */
    static final int MAX_BYTES_MINIATURA = 150 * 1024;
    static final int MAX_LADO_MINIATURA = 640;

    /**
     * Foto grande y, opcionalmente, su miniatura WebP (~480 px) en la MISMA subida: misma sesión, mismo negocio y el
     * mismo filtro de imágenes para las dos. La miniatura se guarda junto a la grande como {@code <clave>_t.webp}
     * (convención de nombre, sin columna nueva) solo si la grande quedó publicada como WebP y la miniatura también
     * quedó aprobada; si la grande queda en revisión o la miniatura no es aprobada, se descarta (las tarjetas usan la
     * grande por el proxy). Si el filtro rechaza cualquiera de las dos, no se guarda ninguna. La miniatura nunca hace
     * fallar la subida de la grande por un error de almacenamiento.
     */
    public String subirPublicaConMiniatura(MultipartFile file, MultipartFile thumb, String carpeta, String origen)
            throws IOException {
        if (thumb == null || thumb.isEmpty()) return subirPublica(file, carpeta, origen);
        byte[] mini = validarMiniatura(thumb);
        String modoOrigen = modoEfectivo(origen);
        boolean miniAprobada = true;
        if (MODO_ACTIVO.equals(modoOrigen)) miniAprobada = miniaturaAprobada(mini, carpeta, origen);
        String url = subirPublica(file, carpeta, origen);
        if (!miniAprobada || esUrlEnRevision(url)) return url;
        try {
            String clave = storage.claveDeUrlPublica(url);
            String claveMini = StorageUrlHelper.claveMiniatura(clave);
            if (claveMini == null || !clave.startsWith(carpeta + "/")) return url;
            storage.subirMiniaturaPublica(mini, claveMini);
            if (MODO_SOMBRA.equals(modoOrigen)) {
                registrarSombra(mini, "webp", carpeta, origen, storage.prefijoUrlPublica() + "/" + claveMini);
            }
        } catch (Exception e) {
            log.warn("[moderacion-imagen] no se guardó la miniatura: {}", e.getClass().getSimpleName());
        }
        return url;
    }

    /** WebP estático, pequeño, validado y limpio (ver {@link StorageImageValidator#normalizar}). */
    private byte[] validarMiniatura(MultipartFile thumb) throws IOException {
        if (thumb.getSize() > MAX_BYTES_MINIATURA) throw new IllegalArgumentException("La miniatura es demasiado pesada");
        byte[] bytes = VALIDADOR.validarArchivo(thumb);
        if (!"webp".equals(StorageUrlHelper.obtenerExtension(thumb.getOriginalFilename()))) {
            throw new IllegalArgumentException("La miniatura debe ser WebP");
        }
        var limpia = VALIDADOR.normalizar(bytes, "webp");
        if (!"webp".equals(limpia.extension())) throw new IllegalArgumentException("La miniatura no puede ser animada");
        var info = com.hotclick.service.storage.WebpInspector.inspeccionar(limpia.bytes());
        if (Math.max(info.ancho(), info.alto()) > MAX_LADO_MINIATURA) {
            throw new IllegalArgumentException("La miniatura es demasiado grande");
        }
        return limpia.bytes();
    }

    /**
     * Modo activo: la miniatura pasa por el analizador antes de publicar la grande. Rechazada → la evidencia queda en
     * privado y se corta toda la subida ({@link ImagenRechazadaException}); en duda → solo se descarta la miniatura.
     */
    private boolean miniaturaAprobada(byte[] mini, String carpeta, String origen) {
        ImagenModerada fila = nuevaFila(mini, "webp", carpeta, origen, MODO_ACTIVO);
        AnalizadorImagen.Veredicto v = veredictoPrevioOAnalizar(fila.getSha256(), mini, timeoutActivoMs);
        aplicarVeredicto(fila, v);
        if (ImagenModerada.APROBADA.equals(v.estado())) return true;
        if (ImagenModerada.RECHAZADA.equals(v.estado())) {
            String clave = storage.subirCuarentena(mini, "webp");
            fila.setClaveCuarentena(clave);
            fila.setExtension(extensionDeClave(clave, fila.getExtension()));
            guardarConEvento(fila, ACTOR_SISTEMA, fila.getEstado(), v.motivo(), v);
            alertarRechazoGrave(fila);
            throw new ImagenRechazadaException(v.motivo());
        }
        return false;
    }

    /** Foto del espacio de contenido de una tienda: modo activo y política v3. */
    public String subirContenido(MultipartFile file, boolean negocioModa) throws IOException {
        return subirPublica(file, CARPETA_CONTENIDO, ORIGEN_CONTENIDO, negocioModa);
    }

    /** True si la URL devuelta por una subida es la de "en revisión" (la foto espera a un admin). */
    public static boolean esUrlEnRevision(String url) {
        return url != null && url.startsWith(RUTA_PUBLICA);
    }

    /**
     * Analiza los fotogramas de un video subido (política v3 para fotogramas: lo grave rechaza; el texto manda a
     * revisión, nunca rechaza). Devuelve el peor veredicto. Nunca guarda los fotogramas ni toca el bucket.
     * Siempre activo: no depende del modo global.
     */
    public AnalizadorImagen.Veredicto analizarFotogramas(List<byte[]> fotogramasJpeg, boolean negocioModa) {
        ContextoModeracion ctx = ContextoModeracion.fotogramaContenido(negocioModa);
        AnalizadorImagen.Veredicto peor = null;
        for (byte[] f : fotogramasJpeg) {
            AnalizadorImagen.Veredicto v = analizador.analizar(f, timeoutActivoMs, ctx);
            if (peor == null || riesgo(v.estado()) > riesgo(peor.estado())) peor = v;
        }
        if (peor == null) {
            return new AnalizadorImagen.Veredicto(ImagenModerada.PENDIENTE_REVISION,
                PoliticaModeracionImagen.MOTIVO_SIN_ANALISIS, "{}", 0);
        }
        return peor;
    }

    private static int riesgo(String estado) {
        if (ImagenModerada.RECHAZADA.equals(estado)) return 2;
        return ImagenModerada.PENDIENTE_REVISION.equals(estado) ? 1 : 0;
    }

    /** Imagen descargada de afuera (Telegram, importación de catálogo por URL). */
    public String subirDescargada(byte[] bytes, String urlOrigen, String contentType, String carpeta, String origen)
            throws IOException {
        if (MODO_OFF.equals(modo())) return storage.subirImagenDescargada(bytes, urlOrigen, contentType, carpeta);
        String ext = extensionDe(urlOrigen, contentType);
        if (MODO_SOMBRA.equals(modo())) {
            String url = storage.subirImagenDescargada(bytes, urlOrigen, contentType, carpeta);
            registrarSombra(bytes, ext, carpeta, origen, url);
            return url;
        }
        if (ext == null || !VALIDADOR.tienesMagicBytesValidos(ext, bytes)) {
            throw new IllegalArgumentException("El contenido del archivo no coincide con su extensión");
        }
        return subirActivo(bytes, ext, carpeta, origen,
            () -> storage.subirImagenDescargada(bytes, urlOrigen, contentType, carpeta));
    }

    /** Bytes generados por el servidor (páginas de PDF rasterizadas). */
    public String subirBytes(byte[] bytes, String extension, String carpeta, String origen) {
        if (MODO_OFF.equals(modo())) return storage.subirImagenBytes(bytes, extension, carpeta);
        if (MODO_SOMBRA.equals(modo())) {
            String url = storage.subirImagenBytes(bytes, extension, carpeta);
            registrarSombra(bytes, extension, carpeta, origen, url);
            return url;
        }
        try {
            return subirActivo(bytes, extension, carpeta, origen, () -> storage.subirImagenBytes(bytes, extension, carpeta));
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo subir la imagen", e);
        }
    }

    /**
     * Foto que NUNCA se publica (solicitudes de servicio, endpoint sin cuenta): se re-codifica, se guarda en el
     * bucket privado bajo {@code carpeta} y pasa por el filtro igual que una pública. Devuelve la clave privada;
     * solo se sirve con una URL firmada de vida corta.
     * <ul>
     *   <li>off: solo se guarda en privado.</li>
     *   <li>sombra: se guarda, se registra y se analiza en segundo plano.</li>
     *   <li>activo: se analiza antes de responder; prohibida → {@link ImagenRechazadaException} (la copia queda como
     *       evidencia en privado).</li>
     * </ul>
     * Aprobarla en la cola del admin no la publica ({@link #esPrivada}).
     */
    public String subirPrivadaModerada(MultipartFile file, String carpeta, String origen) throws IOException {
        byte[] bytes = VALIDADOR.validarArchivo(file);
        String ext = StorageUrlHelper.obtenerExtension(file.getOriginalFilename());
        String clave = storage.subirPrivadaLimpia(bytes, ext, carpeta);
        if (MODO_OFF.equals(modo())) return clave;
        ImagenModerada fila = nuevaFila(bytes, ext, carpeta, origen, modo());
        fila.setClaveCuarentena(clave);
        fila.setExtension(extensionDeClave(clave, fila.getExtension()));
        if (MODO_SOMBRA.equals(modo())) {
            try {
                repo.save(fila);
                Long id = fila.getId();
                executor.execute(() -> analizarEnSegundoPlano(id, bytes));
            } catch (Exception e) {
                log.warn("[moderacion-imagen] no se pudo registrar la foto privada en modo sombra: {}", e.getClass().getSimpleName());
            }
            return clave;
        }
        AnalizadorImagen.Veredicto v = veredictoPrevioOAnalizar(fila.getSha256(), bytes, timeoutActivoMs);
        aplicarVeredicto(fila, v);
        guardarConEvento(fila, ACTOR_SISTEMA, fila.getEstado(), v.motivo(), v);
        if (ImagenModerada.RECHAZADA.equals(v.estado())) {
            alertarRechazoGrave(fila);
            throw new ImagenRechazadaException(v.motivo());
        }
        return clave;
    }

    /** Las fotos de origen privado viven solo en el bucket privado: ni la aprobación del admin las publica. */
    public static boolean esPrivada(ImagenModerada f) {
        return f != null && f.getOrigen() != null && ORIGENES_PRIVADOS.contains(f.getOrigen());
    }

    /** Fila del filtro de una foto privada, por su clave en el bucket privado. */
    public Optional<ImagenModerada> porClavePrivada(String clave) {
        if (clave == null || clave.isBlank()) return Optional.empty();
        return repo.findFirstByClaveCuarentenaOrderByIdDesc(clave);
    }

    /** La foto privada ya no está en el bucket: la fila del filtro se queda, sin clave que abrir. */
    public void olvidarPrivada(String clave) {
        porClavePrivada(clave).ifPresent(fila -> {
            fila.setClaveCuarentena(null);
            repo.save(fila);
        });
    }

    /**
     * True si la clave del bucket público es de una imagen que este sistema subió y registró, y el filtro deja
     * usarla: en modo activo solo APROBADA; en sombra basta con estar registrada (sombra nunca bloquea, pero cada
     * fila pasa por el analizador). En off no se registra nada y solo queda el control por prefijo del bucket.
     */
    public boolean clavePublicaUsable(String clave) {
        if (clave == null || clave.isBlank()) return false;
        if (MODO_OFF.equals(modo())) return true;
        ImagenModerada fila = repo.findFirstByClavePublicaOrderByIdDesc(clave).orElse(null);
        return fila != null && filaUsable(fila);
    }

    /** URL "en revisión" ({@link #RUTA_PUBLICA}{@code uuid}): solo si la fila existe, es pública y no está rechazada. */
    public boolean enRevisionUsable(String uuid) {
        ImagenModerada fila = repo.findByUuid(uuid).orElse(null);
        return fila != null && !esPrivada(fila) && !ImagenModerada.RECHAZADA.equals(fila.getEstado());
    }

    /**
     * True si la URL es de una foto que ESTE negocio subió por el espacio de contenido (origen CONTENIDO) y no fue
     * rechazada. Acepta la URL "en revisión" ({@link #RUTA_PUBLICA}uuid) y la URL pública ya aprobada. Impide usar
     * en un contenido la foto de otro negocio o una foto que no pasó por las reglas del contenido (por ejemplo, la de
     * un producto).
     */
    public boolean esImagenDeContenidoDe(String url, Long empresaId) {
        if (url == null || empresaId == null) return false;
        return filaDeUrl(url).filter(f -> usablePor(f, empresaId, ORIGEN_CONTENIDO)).isPresent();
    }

    /**
     * True si {@code url} es, tal cual, la de una imagen que ESTE negocio subió con ese {@code origen} y que no fue
     * rechazada. Una URL externa, de otro negocio, de otro origen o con texto agregado (p. ej. {@code ?x=1}) da false.
     * En modo {@code off} no hay registro: vale solo si está en {@code carpetaPropia}, que lleva el id del negocio y
     * donde el nombre del archivo siempre lo pone el servidor.
     */
    public boolean esImagenPropia(String url, Long empresaId, String origen, String carpetaPropia) {
        if (url == null || empresaId == null || origen == null) return false;
        Optional<ImagenModerada> fila = filaDeUrl(url);
        if (fila.isEmpty()) return MODO_OFF.equals(modoEfectivo(origen)) && estaEnCarpeta(url, carpetaPropia);
        return usablePor(fila.get(), empresaId, origen)
            && (esUrlEnRevision(url) || url.equals(fila.get().getUrlPublica()));
    }

    private boolean estaEnCarpeta(String url, String carpeta) {
        String clave = storage.claveDeUrlPublica(url);
        return clave != null && carpeta != null && clave.startsWith(carpeta + "/") && !clave.contains("..")
            && url.equals(storage.prefijoUrlPublica() + "/" + clave);
    }

    /** URL que se puede mostrar al público; null si la imagen todavía espera a un administrador o fue rechazada en revisión. */
    public String urlMostrable(String url) {
        if (!esUrlEnRevision(url)) return url;
        return filaDeUrl(url).filter(f -> ImagenModerada.APROBADA.equals(f.getEstado()))
            .map(ImagenModerada::getUrlPublica).orElse(null);
    }

    /**
     * Como {@link #urlMostrable}, y además null si la fila de la imagen (por URL de revisión o por URL directa del
     * bucket) fue RECHAZADA: rechazar en la cola de imágenes retira la imagen de donde se use como fondo público.
     */
    public String urlMostrableSinRechazadas(String url) {
        if (url == null) return null;
        if (esUrlEnRevision(url)) return urlMostrable(url);
        return filaDeUrl(url).filter(f -> ImagenModerada.RECHAZADA.equals(f.getEstado())).isPresent() ? null : url;
    }

    /** Estado de la fila del filtro para esa URL (de revisión o directa del bucket); vacío si no hay fila. */
    public Optional<String> estadoDeUrl(String url) {
        return url == null ? Optional.empty() : filaDeUrl(url).map(ImagenModerada::getEstado);
    }

    private static boolean usablePor(ImagenModerada f, Long empresaId, String origen) {
        return origen.equals(f.getOrigen()) && empresaId.equals(f.getEmpresaId())
            && !ImagenModerada.RECHAZADA.equals(f.getEstado());
    }

    private Optional<ImagenModerada> filaDeUrl(String url) {
        if (esUrlEnRevision(url)) return repo.findByUuid(url.substring(RUTA_PUBLICA.length()).toLowerCase(Locale.ROOT));
        String clave = storage.claveDeUrlPublica(url);
        return clave == null ? Optional.empty() : repo.findFirstByClavePublicaOrderByIdDesc(clave);
    }

    private boolean filaUsable(ImagenModerada f) {
        if (esPrivada(f)) return false;
        return !MODO_ACTIVO.equals(modo()) || ImagenModerada.APROBADA.equals(f.getEstado());
    }

    @FunctionalInterface
    interface SubidaPublica {
        String subir() throws IOException;
    }

    private String subirActivo(byte[] bytes, String ext, String carpeta, String origen, SubidaPublica publicar)
            throws IOException {
        return subirActivo(bytes, ext, carpeta, origen, publicar, ContextoModeracion.GENERAL);
    }

    private String subirActivo(byte[] bytes, String ext, String carpeta, String origen, SubidaPublica publicar,
                               ContextoModeracion contexto) throws IOException {
        ImagenModerada fila = nuevaFila(bytes, ext, carpeta, origen, MODO_ACTIVO);
        AnalizadorImagen.Veredicto v = veredictoPrevioOAnalizar(fila.getSha256(), bytes, timeoutActivoMs, contexto);
        aplicarVeredicto(fila, v, PoliticaModeracionImagen.versionPara(contexto));
        if (ImagenModerada.APROBADA.equals(v.estado())) {
            String url = publicar.subir();
            fila.setUrlPublica(url);
            fila.setClavePublica(storage.claveDeUrlPublica(url));
            fila.setExtension(extensionDeClave(fila.getClavePublica(), fila.getExtension()));
            guardarConEvento(fila, ACTOR_SISTEMA, ImagenModerada.APROBADA, null, v);
            return url;
        }
        String clave = storage.subirCuarentena(bytes, normalizarExt(ext));
        fila.setClaveCuarentena(clave);
        fila.setExtension(extensionDeClave(clave, fila.getExtension()));
        guardarConEvento(fila, ACTOR_SISTEMA, fila.getEstado(), v.motivo(), v);
        if (ImagenModerada.RECHAZADA.equals(v.estado())) {
            alertarRechazoGrave(fila);
            throw new ImagenRechazadaException(v.motivo());
        }
        return RUTA_PUBLICA + fila.getUuid();
    }

    /** Modo sombra: nunca bloquea. Cualquier error al registrar se loguea y la subida sigue. */
    private void registrarSombra(byte[] bytes, String ext, String carpeta, String origen, String url) {
        try {
            ImagenModerada fila = nuevaFila(bytes, ext, carpeta, origen, MODO_SOMBRA);
            fila.setUrlPublica(url);
            fila.setClavePublica(storage.claveDeUrlPublica(url));
            fila.setExtension(extensionDeClave(fila.getClavePublica(), fila.getExtension()));
            repo.save(fila);
            Long id = fila.getId();
            executor.execute(() -> analizarEnSegundoPlano(id, bytes));
        } catch (Exception e) {
            log.warn("[moderacion-imagen] no se pudo registrar la imagen en modo sombra: {}", e.getClass().getSimpleName());
        }
    }

    void analizarEnSegundoPlano(Long id, byte[] bytes) {
        try {
            ImagenModerada fila = repo.findById(id).orElse(null);
            if (fila == null) return;
            AnalizadorImagen.Veredicto v = veredictoPrevioOAnalizar(fila.getSha256(), bytes, timeoutSombraMs);
            aplicarVeredicto(fila, v);
            guardarConEvento(fila, ACTOR_SISTEMA, fila.getEstado(), v.motivo(), v);
            if (ImagenModerada.RECHAZADA.equals(fila.getEstado())) alertarRechazoGrave(fila);
        } catch (Exception e) {
            log.warn("[moderacion-imagen] análisis en segundo plano falló (id={}): {}", id, e.getClass().getSimpleName());
        }
    }

    private AnalizadorImagen.Veredicto veredictoPrevioOAnalizar(String sha, byte[] bytes, long timeoutMs) {
        return veredictoPrevioOAnalizar(sha, bytes, timeoutMs, ContextoModeracion.GENERAL);
    }

    private AnalizadorImagen.Veredicto veredictoPrevioOAnalizar(String sha, byte[] bytes, long timeoutMs,
                                                                ContextoModeracion contexto) {
        // El veredicto de otro origen no vale para el contenido (reglas distintas, y depende del tipo de negocio).
        if (contexto.esContenido()) return analizador.analizar(bytes, timeoutMs, contexto);
        Optional<ImagenModerada> previa = repo.findFirstBySha256AndEstadoInOrderByIdDesc(sha,
            List.of(ImagenModerada.APROBADA, ImagenModerada.RECHAZADA));
        if (previa.isPresent()) {
            ImagenModerada p = previa.get();
            return new AnalizadorImagen.Veredicto(p.getEstado(), p.getMotivo(),
                "{\"reutilizado\":" + p.getId() + "}", 0);
        }
        return analizador.analizar(bytes, timeoutMs);
    }

    private void aplicarVeredicto(ImagenModerada fila, AnalizadorImagen.Veredicto v) {
        aplicarVeredicto(fila, v, PoliticaModeracionImagen.VERSION);
    }

    private void aplicarVeredicto(ImagenModerada fila, AnalizadorImagen.Veredicto v, String version) {
        fila.setEstado(v.estado());
        fila.setMotivo(v.motivo());
        fila.setPuntajes(v.puntajesJson());
        fila.setVersionPolitica(version);
        fila.setAnalizadoEn(LocalDateTime.now());
    }

    private ImagenModerada nuevaFila(byte[] bytes, String ext, String carpeta, String origen, String modoFila) {
        ImagenModerada f = new ImagenModerada();
        f.setUuid(UUID.randomUUID().toString());
        f.setOrigen(origen == null ? "DESCONOCIDO" : origen);
        f.setCarpeta(carpeta);
        f.setExtension(normalizarExt(ext));
        f.setSha256(sha256(bytes));
        f.setModo(modoFila);
        f.setEmpresaId(empresaActualSegura());
        f.setUsuarioId(usuarioActualSeguro());
        return f;
    }

    private void guardarConEvento(ImagenModerada fila, String actor, String accion, String detalle,
                                  AnalizadorImagen.Veredicto v) {
        repo.save(fila);
        eventos.save(new ImagenModeracionEvento(fila.getId(), actor, accion, recortar(detalle, 300),
            v == null ? null : v.puntajesJson(), v == null ? null : (int) Math.min(Integer.MAX_VALUE, v.latenciaMs())));
    }

    /**
     * Rechazo grave (posible menor en contexto sexual, desnudez explícita, gore, drogas): la evidencia ya quedó
     * guardada y se avisa al admin por el canal interno, SIN la foto ni su URL. Nada se envía a terceros.
     * En modo sombra también avisa, marcado como modo prueba.
     */
    private void alertarRechazoGrave(ImagenModerada fila) {
        if (PoliticaModeracionImagen.MOTIVO_MENOR.equals(fila.getMotivo())) {
            log.error("[moderacion-imagen] ALERTA: posible menor en contexto sexual. Imagen id={} (conservar evidencia, "
                + "revisar deber de denuncia).", fila.getId());
        }
        if (aviso != null) aviso.avisar(fila);
    }

    // ── Revisión del admin ─────────────────────────────────────────────────────

    public Page<ImagenModerada> listar(List<String> estados, int pagina, int tamano) {
        return repo.findByEstadoInOrderByCreadoEnAsc(estados, PageRequest.of(Math.max(0, pagina), Math.clamp(tamano, 1, 100)));
    }

    public Map<String, Long> conteos() {
        Map<String, Long> m = new LinkedHashMap<>();
        m.put(ImagenModerada.PENDIENTE_REVISION, repo.countByEstado(ImagenModerada.PENDIENTE_REVISION));
        m.put(ImagenModerada.RECHAZADA, repo.countByEstado(ImagenModerada.RECHAZADA));
        m.put(ImagenModerada.PENDIENTE_ANALISIS, repo.countByEstado(ImagenModerada.PENDIENTE_ANALISIS));
        m.put(ImagenModerada.APROBADA, repo.countByEstado(ImagenModerada.APROBADA));
        return m;
    }

    public byte[] leerArchivo(Long id) {
        ImagenModerada f = buscar(id);
        if (f.getClaveCuarentena() != null) return storage.leerPrivado(f.getClaveCuarentena());
        if (f.getClavePublica() != null) return storage.leerPublico(f.getClavePublica());
        throw new RecursoNoEncontradoException("La imagen ya no está guardada");
    }

    public String extensionDe(Long id) {
        return buscar(id).getExtension();
    }

    public ImagenModerada aprobar(Long id, Long adminId) {
        ImagenModerada f = buscar(id);
        if (f.getClaveCuarentena() != null && !esPrivada(f)) {
            String url = storage.publicarDesdeCuarentena(f.getClaveCuarentena(), f.getExtension(),
                f.getCarpeta() == null ? "productos" : f.getCarpeta());
            f.setUrlPublica(url);
            f.setClavePublica(storage.claveDeUrlPublica(url));
            f.setExtension(extensionDeClave(f.getClavePublica(), f.getExtension()));
            f.setClaveCuarentena(null);
        }
        f.setEstado(ImagenModerada.APROBADA);
        f.setRevisadoPor(adminId);
        f.setRevisadoEn(LocalDateTime.now());
        guardarConEvento(f, "admin:" + adminId, "APROBADA_ADMIN", null, null);
        return f;
    }

    /**
     * Rechazo del admin. La imagen en cuarentena sigue en privado (evidencia). Una imagen que ya era pública
     * (modo sombra o fotos viejas) NO se despublica sola: el admin retira el producto si hace falta.
     */
    public ImagenModerada rechazar(Long id, Long adminId, String motivo) {
        ImagenModerada f = buscar(id);
        f.setEstado(ImagenModerada.RECHAZADA);
        String m = motivo == null || motivo.isBlank() ? "Rechazada por el administrador" : motivo.trim();
        f.setMotivo(recortar(m, 200));
        f.setRevisadoPor(adminId);
        f.setRevisadoEn(LocalDateTime.now());
        guardarConEvento(f, "admin:" + adminId, "RECHAZADA_ADMIN", m, null);
        return f;
    }

    public Optional<ImagenModerada> porUuid(String uuid) {
        return repo.findByUuid(uuid);
    }

    private ImagenModerada buscar(Long id) {
        return repo.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("Imagen", id));
    }

    // ── Re-moderación de las fotos de producto ya publicadas ──────────────────

    /**
     * Analiza una foto de producto ya publicada y registra el veredicto (re-moderación manual, ver
     * {@link com.hotclick.service.moderacion.RemoderacionImagenes}). Nunca despublica ni cambia productos.
     */
    public boolean remoderarUna(String url, String clave) {
        try {
            byte[] bytes = storage.leerPublico(clave);
            ImagenModerada fila = nuevaFila(bytes, StorageUrlHelper.obtenerExtension(clave), null, ORIGEN_LEGADO, MODO_SOMBRA);
            fila.setUrlPublica(url);
            fila.setClavePublica(clave);
            AnalizadorImagen.Veredicto v = veredictoPrevioOAnalizar(fila.getSha256(), bytes, timeoutSombraMs);
            aplicarVeredicto(fila, v);
            guardarConEvento(fila, "remoderacion", fila.getEstado(), v.motivo(), v);
            if (ImagenModerada.RECHAZADA.equals(fila.getEstado())) alertarRechazoGrave(fila);
            return true;
        } catch (Exception e) {
            log.warn("[moderacion-imagen] re-moderación: no se pudo leer una foto: {}", e.getClass().getSimpleName());
            return false;
        }
    }

    // ── utilidades ─────────────────────────────────────────────────────────────

    private Long empresaActualSegura() {
        try {
            return companyScope == null ? null : companyScope.getCurrentEmpresaIdOrOwn();
        } catch (Exception e) {
            return null; // anónimo, Telegram o tarea de fondo: sin contexto de seguridad
        }
    }

    private Long usuarioActualSeguro() {
        try {
            return companyScope == null ? null : companyScope.getCurrentUserId();
        } catch (Exception e) {
            return null;
        }
    }

    private static String extensionDe(String urlOrigen, String contentType) {
        String ext = StorageUrlHelper.obtenerExtension(urlOrigen);
        if (!StorageUrlHelper.ALLOWED_EXTENSIONS.containsKey(ext)) ext = StorageUrlHelper.extensionDesdeContentType(contentType);
        return ext;
    }

    /** La re-codificación puede cambiar el formato (GIF/WebP → PNG/JPG): la extensión real es la de la clave. */
    private static String extensionDeClave(String clave, String porDefecto) {
        String e = StorageUrlHelper.obtenerExtension(clave);
        return StorageUrlHelper.ALLOWED_EXTENSIONS.containsKey(e) ? e : porDefecto;
    }

    private static String normalizarExt(String ext) {
        if (ext == null) return "jpg";
        String e = ext.toLowerCase(Locale.ROOT);
        return StorageUrlHelper.ALLOWED_EXTENSIONS.containsKey(e) ? e : "jpg";
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes == null ? new byte[0] : bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String recortar(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
