package com.hotclick.controller;

import com.hotclick.catalogo.CatalogoPublicoGate;
import com.hotclick.model.BlogEntrada;
import com.hotclick.controller.spa.SpaSeoSupport;
import com.hotclick.repository.BlogEntradaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.seo.SeoPublicoService;
import com.hotclick.service.producto.CategoriaPublicaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.nio.charset.StandardCharsets;

/**
 * Forwards SPA routes to index.html so React Router handles client-side navigation.
 * For /productos/{id}, injects product-specific meta tags into the HTML before serving,
 * so crawlers that don't execute JS still see unique title/description per product.
 */
@Controller
public class SpaController {

    @Autowired
    private ProductoRepository productoRepository;

    @Autowired
    private BlogEntradaRepository blogEntradaRepository;

    @Autowired
    private EmpresaRepository empresaRepository;

    @Autowired
    private SpaSeoSupport spaSeoSupport;

    @Autowired
    private SeoPublicoService seoPublicoService;

    @Autowired
    private CategoriaPublicaService categoriaPublicaService;

    @Value("${hotclick.ocasiones.enabled:false}")
    private boolean ocasionesActivas;

    @Value("classpath:/static/index.html")
    private Resource indexHtmlResource;

    private volatile String indexHtmlContent;

    @PostConstruct
    public void loadIndex() throws IOException {
        indexHtmlContent = new String(indexHtmlResource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }

    /** Product detail — injects product-specific meta tags for crawlers. */
    @GetMapping(value = "/productos/{id}", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<String> productPage(@PathVariable String id) {
        try {
            long productId = Long.parseLong(id);
            return productoRepository.findById(productId)
                .filter(p -> p.getEstado() != null && p.getEstado() == 1)
                // Mismo criterio de visibilidad que el catálogo público y ProductoAccessGuard.
                .filter(p -> productoRepository.esPublicable(p.getId()))
                .map(p -> ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
                    .body(spaSeoSupport.injectProductMeta(indexHtmlContent, p)))
                .orElseGet(() -> serveNotFound(id));
        } catch (NumberFormatException e) {
            return serveNotFound(id);
        }
    }

    /** Blog post detail — injects article-specific meta tags for crawlers. */
    @GetMapping(value = "/blog/{slug}", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<String> blogPostPage(@PathVariable String slug) {
        var opt = blogEntradaRepository.findBySlug(slug);
        if (opt.isEmpty()) return blogNoEncontrado(slug);
        BlogEntrada e = opt.get();
        if (!Boolean.TRUE.equals(e.getPublicado()) || e.getEstado() == null || e.getEstado() != 1) {
            return blogNoEncontrado(slug);
        }
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
            .body(spaSeoSupport.injectBlogMeta(indexHtmlContent, e));
    }

    /**
     * Tienda pública de un emprendedor: /tienda/{slug} y todas sus sub-rutas.
     * Inyecta meta tags con el branding del negocio para crawlers y redes sociales.
     * Si el slug no existe o la empresa no es pública devuelve la SPA sin meta tags especiales.
     */
    @GetMapping(value = {"/tienda/{slug}", "/tienda/{slug}/**"},
                produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<String> tiendaPage(@PathVariable String slug, HttpServletRequest request) {
        return empresaRepository.findBySlug(slug)
            .filter(e -> "ACTIVO".equals(e.getEstadoEmpresa())
                && Boolean.TRUE.equals(e.getVisibilidadPublica())
                && CatalogoPublicoGate.membresiaConfirmada(e.getEstadoPlan()))
            .<ResponseEntity<String>>map(e -> ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
                .body(spaSeoSupport.injectTiendaMeta(indexHtmlContent, e, request.getRequestURI())))
            .orElseGet(this::serveSpa);
    }

    @GetMapping(value = "/comprar/{slug}", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<String> sectorPage(@PathVariable String slug) {
        return seoPublicoService.sector(slug)
            .map(sector -> html(spaSeoSupport.injectSector(indexHtmlContent, sector)))
            .orElseGet(() -> htmlNoIndex("Sector no encontrado | HotClick",
                "Este sector no está publicado en HotClick.", "/comprar/" + slug));
    }

    /** Página propia de una categoría. Si no existe: HTTP 404 + SPA, que muestra el aviso con enlace a /categorias. */
    @GetMapping(value = "/categoria/{slug}", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<String> categoriaPage(@PathVariable String slug) {
        return categoriaPublicaService.resumen(slug)
            .map(categoria -> html(spaSeoSupport.injectCategoria(indexHtmlContent, categoria)))
            .orElseGet(() -> htmlNoIndex("Categoría no encontrada | HotClick",
                "Esta categoría no existe en HotClick.", "/categorias"));
    }

    /**
     * /marca/{id}: la SPA con noindex y canonical a /categorias. En esta rama React aún no tiene la ruta /marca/:id
     * (la añade el rediseño de «encontrar»), así que el cliente pinta el 404: no debe indexarse ni declarar canonical propio.
     * Cuando la ruta React exista, esta respuesta pasará a indexable con canonical propio.
     */
    @GetMapping(value = "/marca/{id:\\d{1,18}}", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<String> marcaPage(@PathVariable String id) {
        return html(spaSeoSupport.injectNoindex(indexHtmlContent, "Marca | HotClick",
            "Marcas y productos en HotClick, la tienda en línea de Costa Rica.", "/categorias"));
    }

    /**
     * /ocasion/{slug} al cargar o recargar. Sigue al interruptor del servidor: apagado, HTTP 404 como la API de
     * ocasiones; encendido, la SPA con 200 y noindex (todavía no hay título ni descripción por ocasión).
     */
    @GetMapping(value = "/ocasion/{slug:[a-z0-9-]{1,80}}", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<String> ocasionPage(@PathVariable String slug) {
        String titulo = "Ocasiones | HotClick";
        String descripcion = "Productos para cada ocasión en HotClick, la tienda en línea de Costa Rica.";
        if (!ocasionesActivas) return htmlNoIndex(titulo, descripcion, "/categorias");
        return html(spaSeoSupport.injectNoindex(indexHtmlContent, titulo, descripcion, "/categorias"));
    }

    /** Parámetros con los que /productos sigue mostrando resultados (misma regla que destinoCatalogo.ts). */
    private static final Set<String> PARAMS_CONSULTA = Set.of("search", "q", "marcaId", "marcas");
    /** Parámetros del listado viejo: no viajan al destino. El resto (utm_*, ref) sí. */
    private static final Set<String> PARAMS_LISTADO = Set.of("cat", "categoria", "page", "sort", "vista",
        "search", "q", "marcaId", "marcas", "marcaNombre", "ai");

    /**
     * /productos ya no muestra el catálogo mezclado: sin búsqueda ni marca va a /categorias, y los enlaces viejos
     * con ?cat= o ?categoria= van directo a /categoria/{slug} (un solo salto).
     */
    @GetMapping(value = "/productos", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> catalogoPage(HttpServletRequest request) {
        boolean consulta = PARAMS_CONSULTA.stream().anyMatch(p -> tieneValor(request, p))
            || "1".equals(request.getParameter("ai")) || "para_vos".equals(request.getParameter("sort"));
        if (consulta) return consultaCatalogoPage(request);
        String vieja = tieneValor(request, "cat") ? request.getParameter("cat") : request.getParameter("categoria");
        var slug = categoriaPublicaService.slugDeEnlaceViejo(vieja);
        // Una categoría sin productos hoy puede volver mañana: ese salto no es permanente.
        var estado = slug.isEmpty() && vieja != null && !vieja.isBlank()
            ? org.springframework.http.HttpStatus.FOUND
            : org.springframework.http.HttpStatus.MOVED_PERMANENTLY;
        UriComponentsBuilder url = UriComponentsBuilder.fromPath(slug.map(s -> "/categoria/" + s).orElse("/categorias"));
        for (Map.Entry<String, String[]> p : request.getParameterMap().entrySet()) {
            if (PARAMS_LISTADO.contains(p.getKey())) continue;
            url.queryParam(UriUtils.encode(p.getKey(), StandardCharsets.UTF_8), UriUtils.encode(p.getValue()[0], StandardCharsets.UTF_8));
        }
        return ResponseEntity.status(estado)
            .header("Location", url.build(true).toUriString())
            .build();
    }

    /**
     * HTML inicial de /productos con una consulta: solo la página de UNA marca es indexable (canonical con su marcaId);
     * búsquedas, varias marcas, «para vos» y el asistente salen con noindex y canonical a /categorias. Así un rastreador
     * sin JS lee lo mismo que deja React (canonicalCatalogo.ts).
     */
    private ResponseEntity<String> consultaCatalogoPage(HttpServletRequest request) {
        String marcaId = request.getParameter("marcaId");
        boolean soloMarca = marcaId != null && marcaId.matches("[0-9]{1,18}")
            && !tieneValor(request, "search") && !tieneValor(request, "q") && !tieneValor(request, "marcas")
            && !"1".equals(request.getParameter("ai")) && !"para_vos".equals(request.getParameter("sort"));
        if (soloMarca) {
            return html(spaSeoSupport.injectLandingPlan(indexHtmlContent, "Productos de la marca | HotClick",
                "Productos de esta marca en HotClick, la tienda en línea de Costa Rica.", "/productos?marcaId=" + marcaId));
        }
        return html(spaSeoSupport.injectNoindex(indexHtmlContent, "Resultados | HotClick",
            "Resultados de búsqueda en HotClick.", "/categorias"));
    }

    private static boolean tieneValor(HttpServletRequest request, String parametro) {
        String valor = request.getParameter(parametro);
        return valor != null && !valor.isBlank();
    }

    @GetMapping(value = "/tiendas/{provincia}", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<String> provinciaPage(@PathVariable String provincia) {
        return seoPublicoService.provincia(provincia)
            .map(p -> html(spaSeoSupport.injectProvincia(indexHtmlContent, p)))
            .orElseGet(() -> htmlNoIndex("Provincia no encontrada | HotClick",
                "No hay tiendas publicadas en esta provincia.", "/tiendas/" + provincia));
    }

    @GetMapping(value = "/servicios/buscar-producto", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<String> buscarProductoPage() {
        return html(spaSeoSupport.injectBuscarProducto(indexHtmlContent));
    }

    @GetMapping(value = "/servicios/digitalizar-inventario", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<String> digitalizarInventarioPage() {
        return html(spaSeoSupport.injectDigitalizarInventario(indexHtmlContent));
    }

    // ── Landings viejas de planes y /vender: ahora todo va a la landing de negocios ───────────────────────────────

    /** Landing única para quien quiere vender (la sirve {@link LandingParaNegociosController}). */
    static final String LANDING_NEGOCIOS = "/para-negocios";

    /**
     * Las páginas de planes (/emprende, /para-pymes, /negocio-plus-plan, /planes), /vender y el alias viejo
     * /para-emprendedores se retiraron: 301 a /para-negocios, conservando el query (campañas y UTM).
     */
    @GetMapping(value = {"/emprende", "/emprende/", "/para-emprendedores", "/para-emprendedores/", "/para-pymes", "/para-pymes/",
        "/negocio-plus-plan", "/negocio-plus-plan/", "/planes", "/planes/", "/vender", "/vender/"})
    public ResponseEntity<Void> landingsRetiradas(HttpServletRequest request) {
        String query = request.getQueryString();
        return ResponseEntity.status(org.springframework.http.HttpStatus.MOVED_PERMANENTLY)
            .header("Location", LANDING_NEGOCIOS + (query == null || query.isBlank() ? "" : "?" + query))
            .build();
    }

    /**
     * El directorio público de negocios (/negocios y el alias viejo /emprendimientos) está desactivado: 301 al inicio.
     * Las tiendas individuales (/tienda/{slug}) y la API pública siguen igual.
     */
    @GetMapping(value = {"/negocios", "/negocios/", "/emprendimientos", "/emprendimientos/"})
    public ResponseEntity<Void> directorioDesactivado() {
        return ResponseEntity.status(org.springframework.http.HttpStatus.MOVED_PERMANENTLY)
            .header("Location", "/")
            .build();
    }

    /**
     * Direcciones viejas de la caja (atajos y marcadores): no tienen pantalla y daban 401. Van a /caja, que es donde
     * vive hoy. El cobro por QR (/pos/pago/**) no entra aquí.
     */
    @GetMapping(value = {"/pos", "/pos/", "/pos/caja", "/pos/caja/", "/pos/historial", "/pos/historial/"})
    public ResponseEntity<Void> cajaRutaVieja(HttpServletRequest request) {
        String ruta = request.getRequestURI();
        String destino = "/caja";
        if (ruta.contains("/pos/caja")) {
            destino = "/caja/caja";
        } else if (ruta.contains("/pos/historial")) {
            destino = "/caja/historial";
        }
        String query = request.getQueryString();
        return ResponseEntity.status(org.springframework.http.HttpStatus.FOUND)
            .header("Location", destino + (query == null || query.isBlank() ? "" : "?" + query))
            .build();
    }

    /**
     * Páginas públicas indexables sin datos propios en el servidor: el mismo index.html, pero con el canonical, og:url
     * y hreflang de su ruta (QA 2026-11-30, B2: todas decían https://hotclick.lat/ y Google podía tomarlas como la home).
     * El title sale de TITULOS_PUBLICOS; description y robots los pone la página; el bloque fijo se quita al pintarlos (metaInicialesSeo.ts).
     */
    @GetMapping(value = {
        "/descubri",
        "/categorias",
        "/ayuda",
        "/nosotros",
        "/contacto",
        "/informacion",
        "/privacidad",
        "/terminos",
        "/cookies",
        "/envios",
        "/devoluciones",
        "/acuerdo-vendedores",
        "/servicios"
    })
    @ResponseBody
    public ResponseEntity<String> paginaPublica(HttpServletRequest request) {
        String ruta = request.getRequestURI();
        String html = spaSeoSupport.conUrlDeRuta(indexHtmlContent, ruta);
        return html(spaSeoSupport.conTitulo(html, TITULOS_PUBLICOS.get(ruta.replaceAll("(?<=.)/$", ""))));
    }

    /** Título del HTML inicial de cada página pública: el mismo que pinta React en español (N-052). */
    private static final Map<String, String> TITULOS_PUBLICOS = Map.ofEntries(
        Map.entry("/descubri", "Descubrí productos | HotClick"),
        Map.entry("/categorias", "Categorías | HotClick"),
        Map.entry("/ayuda", "Centro de ayuda — HotClick"),
        Map.entry("/nosotros", "Sobre nosotros — HotClick Marketplace Costa Rica"),
        Map.entry("/contacto", "Contacto — HotClick Marketplace Costa Rica"),
        Map.entry("/informacion", "Cómo comprar, envíos y garantía — HotClick"),
        Map.entry("/privacidad", "Política de Privacidad — HotClick Costa Rica"),
        Map.entry("/terminos", "Términos y Condiciones — HotClick Costa Rica"),
        Map.entry("/cookies", "Política de Cookies — HotClick Costa Rica"),
        Map.entry("/envios", "Envíos a todo Costa Rica — HotClick"),
        Map.entry("/devoluciones", "Política de devoluciones — HotClick Costa Rica"),
        Map.entry("/acuerdo-vendedores", "Acuerdo de Vendedores — HotClick Costa Rica"),
        Map.entry("/servicios", "Servicios HotClick — Búsqueda de productos y garantías en Costa Rica")
    );

    /**
     * Blog: mientras no haya artículos publicados el listado sale con noindex (QA 2026-11-30, M2). El sitemap también
     * lo omite. Con el primer artículo publicado vuelve a ser indexable sin tocar nada.
     */
    @GetMapping(value = "/blog", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<String> blogPage() {
        boolean vacio = blogEntradaRepository.findByPublicadoTrueAndEstadoOrderByFechaPublicacionDesc(1).isEmpty();
        if (!vacio) return html(spaSeoSupport.conUrlDeRuta(indexHtmlContent, "/blog"));
        return html(spaSeoSupport.injectNoindex(indexHtmlContent, "Blog HotClick",
            "Artículos y tips sobre tecnología, compras online y emprendimiento en Costa Rica.", "/blog"));
    }

    @GetMapping(value = {
        "/",
        "/buscar/foto",
        "/carrito",
        "/login",
        "/logout",
        "/recuperar-contrasena",
        "/equipo/invitacion",
        "/equipo/invitacion/*", // enlaces viejos con el token en el path: la SPA lo descarta (no lo usa)
        "/registrar-negocio",
        "/sso-callback",
        "/sso-complete",
        "/mode-select",
        "/registro",
        "/registro-empresa",
        "/perfil",
        "/checkout",
        "/mis-pedidos",
        "/mis-pedidos/{id}", // detalle (ruta protegida en la SPA; aquí solo se sirve el index.html, F4-008)
        "/cuenta-suspendida",
        "/tienda-rapida/{token}", // enlace que el negocio comparte con clientes
        "/contenido/{id}",
        "/wishlist",
        "/pago/exito",
        "/pago/cancelado",
        "/registro-empresa/activar-plan",
        "/sin-conexion",
        "/emprendimientos/{slug}",
        "/404",
        "/seleccionar-negocio",
        "/admin/compras",
        "/admin/compras/nueva",
        "/admin/proveedores",
        "/recuperar-carrito/{id}",
        "/encargo/{token}",
        "/r/{token}", // QR de retiro de pedidos de Telegram (página mínima, sin datos personales)
        "/cotizacion/{token}",
        "/seguimiento/{token}",
        "/repartidor/{token}", // ruta del repartidor por enlace (los datos van por /api/repartidor/**)
        "/admin",
        "/admin/{*path}",
        "/plataforma",
        "/plataforma/{*path}",
        "/caja", // caja registradora fuera de /admin (/caja, /caja/caja, /caja/historial): QA B-10
        "/caja/{*path}",
        "/visitante",
        "/visitante/{*path}",
        "/emprendedor",
        "/emprendedor/{*path}",
        "/pyme",
        "/pyme/{*path}",
        "/negocio-plus",
        "/negocio-plus/{*path}",
        "/prototipo",
        "/prototipo/{*path}",
        "/checkout/qr/{token}",
        "/pos/pago",
        "/pos/pago/{*path}",
        "/admin/branding",
        "/admin/plugins",
        "/admin/inventario",
        "/admin/copilot",
        "/admin/executive"
    })
    public String spa(HttpServletRequest request) throws NoResourceFoundException {
        // Un archivo que no existe bajo un comodín (/pyme/recorrido.mp4) es 404, no la SPA con 200 (QA 2026-11-30, B5).
        if (ARCHIVO_ESTATICO.matcher(request.getRequestURI()).find()) {
            throw new NoResourceFoundException(HttpMethod.GET, request.getRequestURI());
        }
        return "forward:/index.html";
    }

    /** Extensiones de archivos estáticos: los tokens con punto (/encargo/{token}) no entran. */
    private static final Pattern ARCHIVO_ESTATICO = Pattern.compile(
        "\\.(?:mp4|webm|mov|m4v|jpe?g|png|gif|webp|avif|svg|ico|css|js|mjs|map|json|txt|xml|pdf|woff2?|ttf)$",
        Pattern.CASE_INSENSITIVE);

    // ── Helpers ───────────────────────────────────────────────────────────────

    private ResponseEntity<String> serveSpa() {
        return html(indexHtmlContent);
    }

    private ResponseEntity<String> html(String body) {
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
            .body(body);
    }

    private ResponseEntity<String> htmlNoIndex(String title, String desc, String path) {
        return ResponseEntity.status(org.springframework.http.HttpStatus.NOT_FOUND)
            .contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
            .body(spaSeoSupport.injectNoindex(indexHtmlContent, title, desc, path));
    }

    /** Artículo inexistente o sin publicar: HTTP 404 + SPA con noindex (QA 2026-11-30, B6). */
    private ResponseEntity<String> blogNoEncontrado(String slug) {
        String path = slug.matches("[a-z0-9-]{1,120}") ? "/blog/" + slug : "/blog";
        return htmlNoIndex("Artículo no encontrado | HotClick", "Este artículo no existe o ya no está publicado.", path);
    }

    /** Soft-404 de producto: HTTP 404 + SPA con noindex para que el cliente muestre UI. */
    private ResponseEntity<String> serveNotFound(String id) {
        return ResponseEntity.status(404)
            .contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
            .body(spaSeoSupport.injectProductNotFoundMeta(indexHtmlContent, id));
    }
}
