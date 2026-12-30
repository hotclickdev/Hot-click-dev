package com.hotclick.controller;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.hotclick.service.contacto.ContactoTextoPublico;
import com.hotclick.model.BlogEntrada;
import com.hotclick.model.Producto;
import com.hotclick.repository.BlogEntradaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.seo.SeoPublicoService;
import com.hotclick.utils.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;


import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

@RestController
public class ProductoFeedController {

    private static final Logger log = LoggerFactory.getLogger(ProductoFeedController.class);

    /**
     * Páginas legales e informativas: indexables y en el sitemap (QA 2026-11-30, M9). Antes /terminos y /privacidad
     * decían noindex y el resto no estaba en el sitemap; un marketplace las necesita encontrables.
     */
    static final String[] PAGINAS_LEGALES = {
        "/terminos", "/privacidad", "/cookies", "/acuerdo-vendedores", "/envios", "/devoluciones", "/ayuda"};

    @Autowired private ProductoRepository    productoRepository;
    @Autowired private BlogEntradaRepository blogEntradaRepository;
    @Autowired private SeoPublicoService     seoPublicoService;
    @Autowired private ContactoTextoPublico  contactoTexto;

    @Value("${app.url:https://hotclick.lat}")
    private String appUrl;

    /**
     * Sitemap y feed se sirven de caché durante 10 minutos: no se recorre el catálogo en cada visita.
     * La clave incluye el host (appUrl) porque el XML depende de él. La carga es única: varias visitas
     * juntas comparten una sola consulta. El XML de respaldo por error nunca se guarda en la caché.
     */
    private final Cache<String, String> sitemapCache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(10))
            .maximumSize(8)
            .build();

    private final Cache<String, String> feedCache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofMinutes(10))
            .maximumSize(8)
            .build();

    // ─── Google Merchant Center Feed ─────────────────────────────────────────

    @GetMapping(value = "/api/public/feed/shopping.xml", produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<String> shoppingFeed() {
        String xml = feedCache.get(appUrl, k -> construirFeedXml());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/xml;charset=UTF-8"))
                .body(xml);
    }

    private String construirFeedXml() {
        List<Producto> productos = productoRepository.findParaFeed();

        StringBuilder xml = new StringBuilder(1024 + productos.size() * 300);
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<rss version=\"2.0\" xmlns:g=\"http://base.google.com/ns/1.0\">\n");
        xml.append("  <channel>\n");
        xml.append("    <title>HOTCLICK Outlet</title>\n");
        xml.append("    <link>").append(appUrl).append("</link>\n");
        xml.append("    <description>Productos de emprendedores, pymes y negocios de Costa Rica. Envío a todo el país.</description>\n");

        for (Producto p : productos) {
            String nombre = (p.getTituloProducto() != null && !p.getTituloProducto().isBlank())
                    ? p.getTituloProducto() : p.getNombreProducto();
            String marcaNombre = p.getMarca() != null ? p.getMarca().getNombreMarca() : null;
            String title    = marcaNombre != null ? nombre + " - " + marcaNombre : nombre;
            String desc     = stripHtml(p.getDescripcionCorta() != null ? p.getDescripcionCorta() : nombre);
            // Plan sin contacto directo: el feed público no lleva teléfonos, correos ni enlaces externos.
            title = contactoTexto.texto(p.getEmpresaId(), title);
            desc  = contactoTexto.texto(p.getEmpresaId(), desc);
            String imagen   = p.getImagenPrincipalUrl() != null ? p.getImagenPrincipalUrl() : "";
            String brand    = marcaNombre != null ? marcaNombre : "HOTCLICK";
            String condicion = condicionGMC(p.getCondicion());

            xml.append("    <item>\n");
            xml.append("      <g:id>").append(p.getId()).append("</g:id>\n");
            xml.append("      <title>").append(xe(title)).append("</title>\n");
            xml.append("      <description>").append(xe(desc)).append("</description>\n");
            xml.append("      <link>").append(xe(appUrl + "/productos/" + p.getId())).append("</link>\n");
            if (!imagen.isBlank()) {
                xml.append("      <g:image_link>").append(xe(imagen)).append("</g:image_link>\n");
            }
            xml.append("      <g:price>").append(p.getPrecioVenta()).append(".00 CRC</g:price>\n");
            xml.append("      <g:availability>in stock</g:availability>\n");
            xml.append("      <g:condition>").append(condicion).append("</g:condition>\n");
            xml.append("      <g:brand>").append(xe(brand)).append("</g:brand>\n");
            xml.append("      <g:identifier_exists>false</g:identifier_exists>\n");
            xml.append("    </item>\n");
        }

        xml.append("  </channel>\n");
        xml.append("</rss>");

        return xml.toString();
    }

    // ─── Sitemap ──────────────────────────────────────────────────────────────

    @GetMapping(value = "/sitemap.xml", produces = MediaType.APPLICATION_XML_VALUE)
    public ResponseEntity<String> sitemap() {
        try {
            String xml = sitemapCache.get(appUrl, k -> buildSitemapXml());
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("application/xml;charset=UTF-8"))
                    .body(xml);
        } catch (Exception e) {
            log.error("Error generando sitemap.xml", e);
            String hoy = LocalDate.now(Constants.ZONA_CR).toString();
            StringBuilder fallback = new StringBuilder(512);
            fallback.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
            fallback.append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
            sitemapUrl(fallback, appUrl + "/", "1.0", "daily", hoy);
            sitemapUrl(fallback, appUrl + "/categorias", "0.9", "daily", hoy);
            sitemapUrl(fallback, appUrl + "/para-negocios", "0.8", "weekly", hoy);
            fallback.append("</urlset>");
            return ResponseEntity.status(HttpStatus.OK)
                    .contentType(MediaType.parseMediaType("application/xml;charset=UTF-8"))
                    .body(fallback.toString());
        }
    }

    private String buildSitemapXml() {
        List<Producto> productos = productoRepository.findActivosVisibles();
        List<BlogEntrada> articulos = blogEntradaRepository
                .findByPublicadoTrueAndEstadoOrderByFechaPublicacionDesc(1);
        String hoy = LocalDate.now(Constants.ZONA_CR).toString();

        StringBuilder xml = new StringBuilder(2048 + productos.size() * 200);
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\"\n");
        xml.append("        xmlns:image=\"http://www.google.com/schemas/sitemap-image/1.1\">\n");

        sitemapUrl(xml, appUrl + "/", "1.0", "daily", hoy);
        sitemapUrl(xml, appUrl + "/categorias", "0.9", "daily", hoy);
        sitemapUrl(xml, appUrl + "/para-negocios", "0.8", "weekly", hoy);
        sitemapUrl(xml, appUrl + "/nosotros", "0.5", "monthly", hoy);
        sitemapUrl(xml, appUrl + "/contacto", "0.5", "monthly", hoy);
        for (String legal : PAGINAS_LEGALES) sitemapUrl(xml, appUrl + legal, "0.3", "yearly", hoy);
        sitemapUrl(xml, appUrl + "/servicios", "0.5", "monthly", hoy);
        sitemapUrl(xml, appUrl + "/servicios/buscar-producto", "0.6", "weekly", hoy);
        sitemapUrl(xml, appUrl + "/servicios/digitalizar-inventario", "0.6", "weekly", hoy);
        // Blog vacío fuera del sitemap: sale con noindex hasta tener artículos (QA 2026-11-30, M2).
        if (!articulos.isEmpty()) sitemapUrl(xml, appUrl + "/blog", "0.6", "weekly", hoy);
        agregarRutasSeo(xml, hoy);

        // /productos no va: sin búsqueda redirige a /categorias, y sus resultados llevan noindex.

        for (Producto p : productos) {
            String lastmod = lastmodProducto(p, hoy);
            String imagen = p.getImagenPrincipalUrl() != null ? p.getImagenPrincipalUrl() : "";
            String nombre = (p.getTituloProducto() != null && !p.getTituloProducto().isBlank())
                ? p.getTituloProducto() : p.getNombreProducto();

            xml.append("  <url>\n");
            xml.append("    <loc>").append(xe(appUrl + "/productos/" + p.getId())).append("</loc>\n");
            xml.append("    <lastmod>").append(lastmod).append("</lastmod>\n");
            xml.append("    <changefreq>weekly</changefreq>\n");
            xml.append("    <priority>0.8</priority>\n");
            if (!imagen.isBlank()) {
                xml.append("    <image:image>\n");
                xml.append("      <image:loc>").append(xe(imagen)).append("</image:loc>\n");
                xml.append("      <image:title>").append(xe(nombre)).append("</image:title>\n");
                xml.append("    </image:image>\n");
            }
            xml.append("  </url>\n");
        }

        for (BlogEntrada a : articulos) {
            String lastmod = a.getFechaPublicacion() != null
                ? a.getFechaPublicacion().toLocalDate().toString() : hoy;
            String slug = a.getSlug() != null && !a.getSlug().isBlank()
                ? a.getSlug() : String.valueOf(a.getId());
            sitemapUrl(xml, appUrl + "/blog/" + slug, "0.7", "monthly", lastmod);
        }

        xml.append("</urlset>");
        return xml.toString();
    }

    /** Tiendas, sectores y provincias. Si falla, el sitemap de productos sigue saliendo. */
    private void agregarRutasSeo(StringBuilder xml, String hoy) {
        try {
            for (String ruta : seoPublicoService.rutasSitemap()) {
                sitemapUrl(xml, appUrl + ruta, "0.7", "weekly", hoy);
            }
        } catch (Exception e) {
            log.warn("Sitemap sin rutas de tiendas, sectores o provincias", e);
        }
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    private static void sitemapUrl(StringBuilder sb, String loc, String priority, String changefreq, String lastmod) {
        sb.append("  <url>\n");
        sb.append("    <loc>").append(xe(loc)).append("</loc>\n");
        sb.append("    <lastmod>").append(lastmod).append("</lastmod>\n");
        sb.append("    <changefreq>").append(changefreq).append("</changefreq>\n");
        sb.append("    <priority>").append(priority).append("</priority>\n");
        sb.append("  </url>\n");
    }

    private static String condicionGMC(String condicion) {
        if (condicion == null) return "new";
        return switch (condicion.toUpperCase(Locale.ROOT)) {
            case "USADO"     -> "used";
            case "COMO_NUEVO" -> "refurbished";
            default           -> "new";
        };
    }

    private static String lastmodProducto(Producto p, String hoy) {
        if (p.getFechaUltimaVenta() != null) return p.getFechaUltimaVenta().toLocalDate().toString();
        if (p.getFechaCreacion() != null) return p.getFechaCreacion().toLocalDate().toString();
        return hoy;
    }

    private static String stripHtml(String s) {
        if (s == null || s.isBlank()) return "";
        return s.replaceAll("<[^>]+>", "").replace("&nbsp;", " ").trim();
    }

    /** Escapa caracteres reservados de XML y elimina controles ilegales. */
    private static String xe(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&') { out.append("&amp;"); continue; }
            if (c == '<') { out.append("&lt;"); continue; }
            if (c == '>') { out.append("&gt;"); continue; }
            if (c == '"') { out.append("&quot;"); continue; }
            if (c == 0x9 || c == 0xA || c == 0xD || (c >= 0x20 && c != 0xFFFE && c != 0xFFFF)) {
                out.append(c);
            }
        }
        return out.toString();
    }
}
