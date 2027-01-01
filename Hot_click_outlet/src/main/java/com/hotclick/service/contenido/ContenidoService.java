package com.hotclick.service.contenido;

import com.hotclick.dto.contenido.ContenidoAdminVista;
import com.hotclick.dto.contenido.ContenidoPublicoVista;
import com.hotclick.dto.contenido.ContenidoRequest;
import com.hotclick.dto.contenido.ContenidoVista;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Contenido;
import com.hotclick.model.ContenidoSubida;
import com.hotclick.model.Empresa;
import com.hotclick.model.ImagenModerada;
import com.hotclick.model.Producto;
import com.hotclick.repository.AuditoriaAdminRepository;
import com.hotclick.repository.ContenidoRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.TextModerationService;
import com.hotclick.service.contacto.ContactoPublicoService;
import com.hotclick.service.contacto.ContactoTextoFiltro;
import com.hotclick.service.moderacion.ImagenRechazadaException;
import com.hotclick.utils.Constants;
import com.hotclick.utils.VideoUrlPermitida;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Espacio de contenido de las tiendas. Reglas de seguridad:
 * <ul>
 *   <li>El negocio llega siempre como parámetro desde el token ({@code CompanyScope}), nunca del cuerpo de la petición.
 *       Todo acceso del vendedor va por {@code id + empresaId}: el contenido de otro negocio es "no encontrado".</li>
 *   <li>Las fotos solo pueden ser las que ese negocio subió por {@link #subirImagen} (origen CONTENIDO).</li>
 *   <li>Los productos relacionados tienen que ser del mismo negocio.</li>
 *   <li>El estado lo decide el servidor: el vendedor solo pide publicar; nunca se publica algo con una foto o un video
 *       en revisión.</li>
 *   <li>Después de un rechazo, todo lo que ese negocio pida publicar pasa por un admin durante
 *       {@value #DIAS_REVISION_TRAS_RECHAZO} días, aunque sea un contenido nuevo.</li>
 *   <li>Lo público es solo PUBLICADO de tiendas visibles.</li>
 * </ul>
 * Los textos del vendedor se guardan tal cual; si alguna vez llegan a una IA, deben pasar por {@code DatosNoConfiables}.
 */
@Service
public class ContenidoService {

    public static final String MENSAJE_EN_REVISION = "En revisión, te avisamos";
    static final String MENSAJE_TEXTO_NO_PERMITIDO = "El contenido de la publicación no está permitido en la plataforma";

    /** Lo mismo que se conserva la auditoría ({@code DataRetentionScheduler}). */
    static final int DIAS_REVISION_TRAS_RECHAZO = 90;

    private final ContenidoRepository repo;
    private final EmpresaRepository empresaRepository;
    private final ProductoRepository productoRepository;
    private final ImageModerationService moderacion;
    private final TextModerationService textModeration;
    private final ContactoPublicoService contactoPublico;
    private final AlmacenVideoContenido almacenVideo;
    private final ContenidoPersistencia persistencia;
    private final ContenidoSubidaService subidas;
    private final AuditoriaAdminRepository auditoria;

    public ContenidoService(ContenidoRepository repo, EmpresaRepository empresaRepository,
                            ProductoRepository productoRepository, ImageModerationService moderacion,
                            TextModerationService textModeration, ContactoPublicoService contactoPublico,
                            AlmacenVideoContenido almacenVideo, ContenidoPersistencia persistencia,
                            ContenidoSubidaService subidas, AuditoriaAdminRepository auditoria) {
        this.repo = repo;
        this.empresaRepository = empresaRepository;
        this.productoRepository = productoRepository;
        this.moderacion = moderacion;
        this.textModeration = textModeration;
        this.contactoPublico = contactoPublico;
        this.almacenVideo = almacenVideo;
        this.persistencia = persistencia;
        this.subidas = subidas;
        this.auditoria = auditoria;
    }

    // ── Fotos ─────────────────────────────────────────────────────────────────

    /** Resultado de subir una foto: la URL a guardar y si espera a un admin. */
    public record ImagenSubida(String url, boolean enRevision) {}

    /**
     * Sube una foto con las reglas del contenido (siempre modo activo, política v3). Rechazo → {@link ContenidoRechazoException}
     * con el mensaje para el vendedor; duda → la foto queda en revisión y se devuelve su URL de "en revisión".
     */
    public ImagenSubida subirImagen(MultipartFile archivo, Long empresaId) throws IOException {
        boolean moda = ContenidoReglas.esNegocioDeModa(categoriaDe(empresaId));
        try {
            String url = moderacion.subirContenido(archivo, moda);
            boolean enRevision = ImageModerationService.esUrlEnRevision(url);
            subidas.registrarImagen(empresaId, url, enRevision);
            return new ImagenSubida(url, enRevision);
        } catch (ImagenRechazadaException e) {
            throw new ContenidoRechazoException(e.getMotivo());
        }
    }

    // ── Vendedor ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<ContenidoVista> listar(Long empresaId, int pagina, int tamano) {
        Pageable p = PageRequest.of(Math.max(0, pagina), Math.clamp(tamano, 1, 50));
        return repo.findByEmpresaIdOrderByActualizadoEnDesc(empresaId, p).map(this::vista);
    }

    @Transactional(readOnly = true)
    public ContenidoVista obtener(Long empresaId, Long id) {
        return vista(propio(empresaId, id));
    }

    @Transactional
    public ContenidoVista crear(Long empresaId, ContenidoRequest r) {
        Contenido c = new Contenido();
        c.setEmpresaId(empresaId);
        aplicar(c, empresaId, r);
        return vista(persistencia.guardar(c));
    }

    /** Editar lo vuelve borrador: hay que publicarlo de nuevo y vuelve a pasar por el filtro. */
    @Transactional
    public ContenidoVista actualizar(Long empresaId, Long id, ContenidoRequest r) {
        Contenido c = propio(empresaId, id);
        aplicar(c, empresaId, r);
        c.setEstado(Contenido.BORRADOR);
        // El motivo de un rechazo se conserva: con él, publicar vuelve a pasar por un admin.
        c.setPublicadoEn(null);
        return vista(persistencia.guardar(c));
    }

    @Transactional
    public void eliminar(Long empresaId, Long id) {
        Contenido c = propio(empresaId, id);
        String clave = c.getVideoClave();
        persistencia.eliminar(c);
        repo.flush();
        if (clave != null && repo.countByVideoClave(clave) == 0) {
            almacenVideo.eliminar(clave);
            subidas.eliminar(clave);
        }
    }

    /**
     * Pide publicar. Si todas las fotos y el video pasaron el filtro → PUBLICADO. Si alguna foto o el video están en
     * duda → EN_REVISION ("En revisión, te avisamos") hasta que un admin los apruebe.
     * Volver a llamarla no guarda nada: si ya está PUBLICADO conserva su fecha (repetir «Publicar» no vuelve a
     * subirlo al primer lugar) y si sigue EN_REVISION no se toca actualizadoEn (el admin vería «el contenido cambió»).
     */
    @Transactional
    public ContenidoVista publicar(Long empresaId, Long id) {
        Contenido c = propio(empresaId, id);
        if (c.getImagenes().isEmpty() && c.getVideoUrl() == null && !c.tieneVideoArchivo()) {
            throw new IllegalArgumentException("Agregá al menos una foto o un video para publicar");
        }
        boolean fotoEnRevision = c.getImagenes().stream().anyMatch(ImageModerationService::esUrlEnRevision);
        boolean algoEnRevision = fotoEnRevision || c.isVideoEnRevision();
        if (Contenido.PUBLICADO.equals(c.getEstado()) && c.getPublicadoEn() != null && !algoEnRevision) return vista(c);
        // Con motivo = ya lo rechazó un admin. La auditoría cubre la copia y el borrar y volver a crear.
        boolean necesitaAdmin = algoEnRevision || c.getMotivo() != null || tuvoRechazoReciente(empresaId);
        if (Contenido.EN_REVISION.equals(c.getEstado()) && necesitaAdmin) return vista(c);
        if (necesitaAdmin) {
            c.setEstado(Contenido.EN_REVISION);
            c.setPublicadoEn(null);
        } else {
            c.setEstado(Contenido.PUBLICADO);
            c.setPublicadoEn(LocalDateTime.now(Constants.ZONA_CR));
        }
        return vista(persistencia.guardar(c));
    }

    /** Se mira en la auditoría, que el vendedor no puede borrar. */
    private boolean tuvoRechazoReciente(Long empresaId) {
        return auditoria.existsByEmpresaIdAndAccionAndFechaAfter(empresaId, AuditoriaAdminRegistroService.CONTENIDO_RECHAZADO,
            LocalDateTime.now(Constants.ZONA_CR).minusDays(DIAS_REVISION_TRAS_RECHAZO));
    }

    private Contenido propio(Long empresaId, Long id) {
        if (empresaId == null || id == null) throw new RecursoNoEncontradoException("Contenido no encontrado");
        // Otro negocio y "no existe" se ven igual: 404, sin pistas de que el id existe.
        return repo.findByIdAndEmpresaId(id, empresaId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Contenido no encontrado"));
    }

    private void aplicar(Contenido c, Long empresaId, ContenidoRequest r) {
        String tipo = r.tipo() == null ? "" : r.tipo().trim().toUpperCase(Locale.ROOT);
        if (!ContenidoReglas.TIPOS.contains(tipo)) {
            throw new IllegalArgumentException("El tipo tiene que ser DETRAS, CONSEJO, USO o HISTORIA");
        }
        String titulo = r.titulo() == null ? "" : r.titulo().trim();
        if (titulo.isEmpty()) throw new IllegalArgumentException("Poné un título");
        String intro = r.intro() == null || r.intro().isBlank() ? null : r.intro().trim();
        List<String> pasos = limpiar(r.pasos(), ContenidoReglas.MAX_PASOS);
        verificarTexto(titulo, intro, pasos);

        String videoUrl = r.videoUrl() == null || r.videoUrl().isBlank() ? null : r.videoUrl().trim();
        String videoClave = r.videoClave() == null || r.videoClave().isBlank() ? null : r.videoClave().trim();
        if (videoUrl != null && videoClave != null) {
            throw new IllegalArgumentException("Elegí un video: o subís el archivo o pegás un enlace, no los dos");
        }
        if (videoUrl != null) {
            VideoUrlPermitida.exigirSegunPlan(videoUrl, contactoPublico.permiteContacto(empresaId));
        }

        c.setTipo(tipo);
        c.setTitulo(titulo);
        c.setIntro(intro);
        c.setPasos(pasos);
        c.setImagenes(validarImagenes(r.imagenes(), c, empresaId));
        c.setProductoIds(validarProductos(r.productoIds(), empresaId));
        c.setVideoUrl(videoUrl);
        aplicarVideoArchivo(c, empresaId, videoClave);
    }

    private void verificarTexto(String titulo, String intro, List<String> pasos) {
        List<String> campos = new ArrayList<>();
        campos.add(titulo);
        campos.add(intro);
        campos.addAll(pasos);
        if (!textModeration.moderar(campos.toArray(new String[0])).safe()) {
            throw new IllegalArgumentException(MENSAJE_TEXTO_NO_PERMITIDO);
        }
    }

    private static List<String> limpiar(List<String> textos, int max) {
        if (textos == null) return new ArrayList<>();
        List<String> limpios = textos.stream().filter(t -> t != null && !t.isBlank()).map(String::trim).toList();
        if (limpios.size() > max) throw new IllegalArgumentException("Hay demasiados pasos (máximo " + max + ")");
        return new ArrayList<>(limpios);
    }

    /** Solo fotos que este negocio subió por el espacio de contenido; las que ya tenía el contenido se mantienen. */
    private List<String> validarImagenes(List<String> urls, Contenido c, Long empresaId) {
        if (urls == null) return new ArrayList<>();
        List<String> limpias = urls.stream().filter(u -> u != null && !u.isBlank()).map(String::trim).distinct().toList();
        if (limpias.size() > ContenidoReglas.MAX_IMAGENES) {
            throw new IllegalArgumentException("Podés subir hasta " + ContenidoReglas.MAX_IMAGENES + " fotos");
        }
        for (String url : limpias) {
            if (c.getImagenes().contains(url)) continue;
            if (!moderacion.esImagenDeContenidoDe(url, empresaId)) {
                throw new IllegalArgumentException("Las fotos tienen que subirse desde el espacio de contenido de tu negocio");
            }
        }
        return new ArrayList<>(limpias);
    }

    private List<Long> validarProductos(List<Long> ids, Long empresaId) {
        if (ids == null || ids.isEmpty()) return new ArrayList<>();
        List<Long> distintos = ids.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (distintos.size() > ContenidoReglas.MAX_PRODUCTOS) {
            throw new IllegalArgumentException("Podés relacionar hasta " + ContenidoReglas.MAX_PRODUCTOS + " productos");
        }
        if (productoRepository.contarPorIdsYEmpresa(distintos, empresaId) != distintos.size()) {
            throw new IllegalArgumentException("Solo podés relacionar productos de tu negocio");
        }
        return new ArrayList<>(distintos);
    }

    private void aplicarVideoArchivo(Contenido c, Long empresaId, String videoClave) {
        if (videoClave == null) {
            c.setVideoClave(null);
            c.setVideoEnRevision(false);
            c.setPosterUrl(null);
            return;
        }
        if (!ContenidoReglas.claveVideoValida(videoClave, empresaId)) {
            throw new IllegalArgumentException("El video no es de tu negocio. Subilo de nuevo.");
        }
        // El estado sale de la tabla de subidas (de ESTE negocio), nunca de en qué bucket está el archivo.
        String veredicto = subidas.veredicto(empresaId, videoClave).orElse(null);
        if (veredicto == null) {
            throw new IllegalArgumentException("No encontramos el video. Subilo de nuevo.");
        }
        if (ContenidoSubida.RECHAZADA.equals(veredicto)) {
            throw new IllegalArgumentException("Ese video no cumple las reglas y no se puede usar. Subí otro.");
        }
        c.setVideoClave(videoClave);
        c.setVideoEnRevision(ContenidoSubida.EN_REVISION.equals(veredicto));
        c.setPosterUrl(ContenidoSubida.APROBADA.equals(veredicto)
            ? almacenVideo.urlPublica(AlmacenVideoContenido.clavePoster(videoClave)) : null);
    }

    /** True si el negocio es de moda/ropa (ahí se acepta una persona modelando la prenda). */
    public boolean esNegocioDeModa(Long empresaId) {
        return ContenidoReglas.esNegocioDeModa(categoriaDe(empresaId));
    }

    private String categoriaDe(Long empresaId) {
        return empresaRepository.findById(empresaId).map(Empresa::getCategoriaNegocio).orElse(null);
    }

    // ── Admin ─────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<ContenidoAdminVista> cola(List<String> estados, int pagina, int tamano) {
        Pageable p = PageRequest.of(Math.max(0, pagina), Math.clamp(tamano, 1, 100));
        return repo.findByEstadoInOrderByActualizadoEnAsc(estados, p).map(this::vistaAdmin);
    }

    @Transactional(readOnly = true)
    public Map<String, Long> conteos() {
        Map<String, Long> m = new LinkedHashMap<>();
        for (String estado : List.of(Contenido.EN_REVISION, Contenido.PUBLICADO, Contenido.RECHAZADO, Contenido.BORRADOR)) {
            m.put(estado, repo.countByEstado(estado));
        }
        return m;
    }

    /** Detalle para el admin (cualquier negocio). El video en revisión se ve con una URL firmada que arma el controlador. */
    @Transactional(readOnly = true)
    public ContenidoAdminVista detalleAdmin(Long id) {
        return vistaAdmin(repo.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("Contenido no encontrado")));
    }

    private static final java.time.Duration VIDA_URL_REVISION = java.time.Duration.ofMinutes(15);

    /** Para el admin: además, URLs firmadas de vida corta del video y el póster que aún están en el bucket privado. */
    private ContenidoAdminVista vistaAdmin(Contenido c) {
        boolean privado = c.tieneVideoArchivo() && c.isVideoEnRevision();
        return new ContenidoAdminVista(vista(c),
            privado ? almacenVideo.urlFirmada(c.getVideoClave(), VIDA_URL_REVISION) : null,
            privado ? almacenVideo.urlFirmada(AlmacenVideoContenido.clavePoster(c.getVideoClave()), VIDA_URL_REVISION) : null);
    }

    /**
     * Aprueba un contenido EN_REVISION: aprueba sus fotos en duda, publica el video del bucket privado y lo deja
     * PUBLICADO. Si el admin ya rechazó alguna foto en la cola de imágenes, no se puede aprobar el contenido.
     */
    @Transactional
    public ContenidoVista aprobar(Long id, Long adminId, LocalDateTime actualizadoEn) throws IOException {
        Contenido c = repo.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("Contenido no encontrado"));
        if (!Contenido.EN_REVISION.equals(c.getEstado())) throw new IllegalArgumentException("Este contenido no está en revisión");
        // Lo que el admin vio tiene que ser lo que se aprueba: si el vendedor lo cambió después, 409.
        if (actualizadoEn == null || !actualizadoEn.truncatedTo(ChronoUnit.MILLIS)
                .equals(c.getActualizadoEn().truncatedTo(ChronoUnit.MILLIS))) {
            throw new ContenidoCambioException();
        }
        List<String> imagenes = new ArrayList<>();
        for (String url : c.getImagenes()) {
            imagenes.add(ImageModerationService.esUrlEnRevision(url) ? aprobarFoto(url, adminId) : url);
        }
        if (c.isVideoEnRevision()) {
            String veredicto = subidas.veredicto(c.getEmpresaId(), c.getVideoClave()).orElse(null);
            if (!ContenidoSubida.EN_REVISION.equals(veredicto)) {
                throw new IllegalArgumentException("El video de este contenido no está en revisión: pedile al negocio que lo suba de nuevo");
            }
            almacenVideo.publicar(c.getVideoClave(), VideoContenidoValidador.contentType(extensionDe(c.getVideoClave())));
            subidas.marcar(c.getVideoClave(), ContenidoSubida.APROBADA);
            c.setVideoEnRevision(false);
            c.setPosterUrl(almacenVideo.urlPublica(AlmacenVideoContenido.clavePoster(c.getVideoClave())));
        }
        c.setImagenes(imagenes);
        c.setEstado(Contenido.PUBLICADO);
        c.setMotivo(null);
        c.setPublicadoEn(LocalDateTime.now(Constants.ZONA_CR));
        return vista(persistencia.guardar(c));
    }

    private String aprobarFoto(String url, Long adminId) {
        String uuid = url.substring(ImageModerationService.RUTA_PUBLICA.length()).toLowerCase(Locale.ROOT);
        ImagenModerada fila = moderacion.porUuid(uuid).orElseThrow(() -> new IllegalArgumentException("Una foto ya no existe"));
        if (ImagenModerada.RECHAZADA.equals(fila.getEstado())) {
            throw new IllegalArgumentException("Una de las fotos fue rechazada: rechazá el contenido o pedí otra foto");
        }
        if (ImagenModerada.APROBADA.equals(fila.getEstado()) && fila.getUrlPublica() != null) return fila.getUrlPublica();
        ImagenModerada aprobada = moderacion.aprobar(fila.getId(), adminId);
        return aprobada.getUrlPublica() != null ? aprobada.getUrlPublica() : url;
    }

    @Transactional
    public ContenidoVista rechazar(Long id, String motivo) {
        Contenido c = repo.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("Contenido no encontrado"));
        // Vale para lo que está en revisión y para retirar lo ya publicado.
        if (!Contenido.EN_REVISION.equals(c.getEstado()) && !Contenido.PUBLICADO.equals(c.getEstado())) {
            throw new IllegalArgumentException("Este contenido no está en revisión ni publicado");
        }
        String m = motivo == null || motivo.isBlank() ? "No cumple las reglas del espacio de contenido" : motivo.trim();
        c.setEstado(Contenido.RECHAZADO);
        c.setMotivo(m.length() > 300 ? m.substring(0, 300) : m);
        c.setPublicadoEn(null);
        if (c.tieneVideoArchivo()) {
            // El archivo se borra abajo: sin esto la vista seguiría armando su URL pública.
            c.setVideoEnRevision(true);
            c.setPosterUrl(null);
        }
        ContenidoVista vista = vista(persistencia.guardar(c));
        if (c.tieneVideoArchivo()) {
            // El video rechazado no se puede volver a adjuntar y no se conserva en el bucket.
            subidas.marcar(c.getVideoClave(), ContenidoSubida.RECHAZADA);
            almacenVideo.eliminar(c.getVideoClave());
        }
        return vista;
    }

    // ── Público ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<ContenidoPublicoVista> publicos(String tipo, String grupo, int pagina, int tamano) {
        Pageable p = PageRequest.of(Math.max(0, pagina), Math.clamp(tamano, 1, 30));
        Page<Contenido> page = repo.findPublicos(tipoFiltro(tipo), grupo == null ? "" : grupo.trim().toLowerCase(Locale.ROOT), p);
        List<ContenidoPublicoVista> items = aPublico(page.getContent());
        return new org.springframework.data.domain.PageImpl<>(items, p, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public Page<ContenidoPublicoVista> publicosDeTienda(Long empresaId, int pagina, int tamano) {
        Pageable p = PageRequest.of(Math.max(0, pagina), Math.clamp(tamano, 1, 30));
        Page<Contenido> page = repo.findPublicosDeEmpresa(empresaId, p);
        return new org.springframework.data.domain.PageImpl<>(aPublico(page.getContent()), p, page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public ContenidoPublicoVista publico(Long id) {
        Contenido c = repo.findPublicoPorId(id).orElseThrow(() -> new RecursoNoEncontradoException("Contenido no encontrado"));
        return aPublico(List.of(c)).get(0);
    }

    @Transactional
    public void sumarVista(Long id) {
        repo.sumarVista(id);
    }

    private static String tipoFiltro(String tipo) {
        if (tipo == null || tipo.isBlank()) return "";
        String t = tipo.trim().toUpperCase(Locale.ROOT);
        return ContenidoReglas.TIPOS.contains(t) ? t : "SIN_RESULTADOS";
    }

    private List<ContenidoPublicoVista> aPublico(List<Contenido> contenidos) {
        if (contenidos.isEmpty()) return List.of();
        Map<Long, Empresa> empresas = empresaRepository
            .findAllById(contenidos.stream().map(Contenido::getEmpresaId).distinct().toList())
            .stream().collect(Collectors.toMap(Empresa::getId, e -> e));
        Map<Long, Producto> productos = productosDe(contenidos);
        List<ContenidoPublicoVista> salida = new ArrayList<>();
        for (Contenido c : contenidos) {
            Empresa e = empresas.get(c.getEmpresaId());
            if (e == null) continue;
            boolean contacto = contactoPublico.permiteContacto(e.getId());
            salida.add(new ContenidoPublicoVista(c.getId(), c.getTipo(),
                texto(c.getTitulo(), contacto), texto(c.getIntro(), contacto),
                c.getPasos().stream().map(p -> texto(p, contacto)).toList(),
                List.copyOf(c.getImagenes()), c.getVideoUrl(), videoArchivoUrl(c), c.getPosterUrl(), c.getVistas(),
                c.getPublicadoEn(),
                new ContenidoPublicoVista.Tienda(e.getSlug(),
                    e.getNombreComercial() != null && !e.getNombreComercial().isBlank() ? e.getNombreComercial() : e.getNombreEmpresa(),
                    e.getLogoUrl(), e.getCategoriaNegocio(), e.getEstiloTienda()),
                productosPublicos(c, e.getId(), productos)));
        }
        return salida;
    }

    /** Los canales de contacto directo solo se muestran en planes que los permiten (misma regla que el catálogo). */
    private static String texto(String t, boolean contactoPermitido) {
        return contactoPermitido ? t : ContactoTextoFiltro.ocultar(t);
    }

    /** Productos relacionados por toda la página, en una sola llamada. Sin ids, sin consulta. */
    private Map<Long, Producto> productosDe(List<Contenido> contenidos) {
        List<Long> ids = contenidos.stream().flatMap(c -> c.getProductoIds().stream()).distinct().toList();
        if (ids.isEmpty()) return Map.of();
        return productoRepository.findAllById(ids).stream().collect(Collectors.toMap(Producto::getId, p -> p));
    }

    /** Sigue a la venta: activo, visible en catálogo y sin vender (igual que el catálogo público). Agotado sí se muestra. */
    private static boolean aLaVenta(Producto p) {
        return Integer.valueOf(1).equals(p.getEstado()) && Boolean.TRUE.equals(p.getVisibleCatalogo())
            && !Boolean.TRUE.equals(p.getVendido());
    }

    /** Orden elegido por el vendedor; solo productos de este negocio que siguen a la venta. */
    private List<ContenidoPublicoVista.Producto> productosPublicos(Contenido c, Long empresaId,
                                                                   Map<Long, Producto> productos) {
        if (c.getProductoIds().isEmpty()) return List.of();
        List<ContenidoPublicoVista.Producto> lista = new ArrayList<>();
        for (Long pid : c.getProductoIds()) {
            Producto p = productos.get(pid);
            if (p != null && aLaVenta(p) && empresaId.equals(p.getEmpresaId())) lista.add(resumen(p));
        }
        return lista;
    }

    private static ContenidoPublicoVista.Producto resumen(Producto p) {
        return new ContenidoPublicoVista.Producto(p.getId(), p.getNombreProducto(), p.getPrecioEfectivo(), p.getImagenPrincipalUrl());
    }

    // ── Mapeo ─────────────────────────────────────────────────────────────────

    private ContenidoVista vista(Contenido c) {
        String archivo = videoArchivoUrl(c);
        return new ContenidoVista(c.getId(), c.getEmpresaId(), c.getTipo(), c.getTitulo(), c.getIntro(),
            List.copyOf(c.getPasos()), List.copyOf(c.getImagenes()), c.getVideoUrl(), c.getVideoClave(), archivo,
            c.isVideoEnRevision(), c.getPosterUrl(), List.copyOf(c.getProductoIds()), c.getEstado(), c.getMotivo(),
            c.getVistas(), c.getPublicadoEn(), c.getCreadoEn(), c.getActualizadoEn());
    }

    /** URL pública del video subido; null si no hay archivo o si aún espera a un admin (vive en el bucket privado). */
    private String videoArchivoUrl(Contenido c) {
        if (!c.tieneVideoArchivo() || c.isVideoEnRevision()) return null;
        return almacenVideo.urlPublica(c.getVideoClave());
    }

    private static String extensionDe(String clave) {
        int punto = clave.lastIndexOf('.');
        return punto < 0 ? "mp4" : clave.substring(punto + 1).toLowerCase(Locale.ROOT);
    }
}
