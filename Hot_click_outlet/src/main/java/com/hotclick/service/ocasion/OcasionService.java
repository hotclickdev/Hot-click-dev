package com.hotclick.service.ocasion;

import com.hotclick.dto.OcasionAdminDTO;
import com.hotclick.dto.OcasionAdminRequest;
import com.hotclick.dto.OcasionDTO;
import com.hotclick.dto.OcasionNegocioDTO;
import com.hotclick.dto.OcasionProductoDTO;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Ocasion;
import com.hotclick.model.ProductoOcasion;
import com.hotclick.repository.OcasionRepository;
import com.hotclick.repository.ProductoOcasionRepository;
import com.hotclick.repository.ProductoRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Ocasiones: lectura pública acotada y edición solo por el administrador. */
@Service
public class OcasionService {

    public static final int MAX_POR_PRODUCTO = 3;
    public static final int LIMITE_DEFECTO = 24;
    public static final int LIMITE_MAXIMO = 60;
    static final int MAX_PAGINA = 200;

    private final OcasionRepository ocasiones;
    private final ProductoOcasionRepository relaciones;
    private final ProductoRepository productos;

    public OcasionService(OcasionRepository ocasiones, ProductoOcasionRepository relaciones,
                          ProductoRepository productos) {
        this.ocasiones = ocasiones;
        this.relaciones = relaciones;
        this.productos = productos;
    }

    @Transactional(readOnly = true)
    public List<OcasionDTO> listarActivas() {
        return ocasiones.findByActivoTrueOrderByOrdenAscIdAsc().stream()
            .map(o -> new OcasionDTO(o.getSlug(), o.getNombreEs(), o.getNombreEn(), o.getNombrePt(), o.getIcono()))
            .toList();
    }

    /** Vacío si la ocasión no existe o está inactiva (el controlador responde 404). */
    @Transactional(readOnly = true)
    public Optional<Page<OcasionProductoDTO>> productos(String slug, int pagina, int limite) {
        return ocasiones.findBySlugAndActivoTrue(normalizar(slug)).map(o ->
            relaciones.productosPublicos(o.getId(), PageRequest.of(pagina(pagina), limite(limite)))
                .map(f -> new OcasionProductoDTO(f.getId(), f.getNombre(), f.getPrecio(), f.getImagenUrl(),
                    f.getNegocioSlug(), f.getNegocioNombre())));
    }

    @Transactional(readOnly = true)
    public Optional<Page<OcasionNegocioDTO>> negocios(String slug, int pagina, int limite) {
        return ocasiones.findBySlugAndActivoTrue(normalizar(slug)).map(o ->
            relaciones.negociosPublicos(o.getId(), PageRequest.of(pagina(pagina), limite(limite)))
                .map(f -> new OcasionNegocioDTO(f.getSlug(), f.getNombre(), f.getLogoUrl(), f.getCategoria(),
                    f.getProductos() == null ? 0 : f.getProductos())));
    }

    /** Lista completa (activas e inactivas) para el administrador. */
    @Transactional(readOnly = true)
    public List<OcasionAdminDTO> listarTodas() {
        return ocasiones.findAllByOrderByOrdenAscIdAsc().stream().map(OcasionService::aAdmin).toList();
    }

    @Transactional
    public OcasionAdminDTO crear(OcasionAdminRequest r) {
        String slug = normalizar(r.slug());
        if (slug.isEmpty()) throw new IllegalArgumentException("Slug requerido");
        if (ocasiones.existsBySlug(slug)) throw new IllegalArgumentException("Ya existe una ocasión con ese slug");
        Ocasion o = new Ocasion();
        o.setSlug(slug);
        aplicar(o, r);
        return aAdmin(ocasiones.save(o));
    }

    /** Edita nombres, ícono, orden y activa/desactiva. El slug no cambia. */
    @Transactional
    public OcasionAdminDTO actualizar(Long id, OcasionAdminRequest r) {
        Ocasion o = ocasiones.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("Ocasión no encontrada"));
        aplicar(o, r);
        return aAdmin(ocasiones.save(o));
    }

    private static void aplicar(Ocasion o, OcasionAdminRequest r) {
        o.setNombreEs(r.nombreEs().trim());
        o.setNombreEn(r.nombreEn().trim());
        o.setNombrePt(r.nombrePt().trim());
        o.setIcono(r.icono() == null || r.icono().isBlank() ? null : r.icono().trim());
        if (r.orden() != null) o.setOrden(r.orden());
        if (r.activo() != null) o.setActivo(r.activo());
    }

    private static OcasionAdminDTO aAdmin(Ocasion o) {
        return new OcasionAdminDTO(o.getId(), o.getSlug(), o.getNombreEs(), o.getNombreEn(), o.getNombrePt(),
            o.getIcono(), o.getOrden(), o.getActivo());
    }

    @Transactional(readOnly = true)
    public List<String> ocasionesDeProducto(Long productoId) {
        productos.findById(productoId).orElseThrow(() -> new RecursoNoEncontradoException("Producto no encontrado"));
        return relaciones.slugsDeProducto(productoId);
    }

    /**
     * El administrador fija (reemplaza) todas las ocasiones de un producto, origen MANUAL. Solo lo llama el
     * controlador ADMIN; los negocios no editan ocasiones.
     *
     * @throws IllegalArgumentException si hay más de 3, repetidas o desconocidas/inactivas
     */
    @Transactional
    public List<String> fijarComoAdmin(Long productoId, List<String> slugsPedidos) {
        productos.findById(productoId).orElseThrow(() -> new RecursoNoEncontradoException("Producto no encontrado"));

        Set<String> slugs = new LinkedHashSet<>();
        for (String s : slugsPedidos == null ? List.<String>of() : slugsPedidos) {
            String n = normalizar(s);
            if (n.isEmpty() || !slugs.add(n)) throw new IllegalArgumentException("Ocasión repetida o vacía");
        }
        if (slugs.size() > MAX_POR_PRODUCTO) throw new IllegalArgumentException("Máximo 3 ocasiones por producto");

        List<Ocasion> encontradas = slugs.isEmpty() ? List.of() : ocasiones.findBySlugInAndActivoTrue(slugs);
        if (encontradas.size() != slugs.size()) throw new IllegalArgumentException("Ocasión desconocida");

        relaciones.borrarDeProducto(productoId);
        relaciones.saveAll(encontradas.stream()
            .map(o -> new ProductoOcasion(productoId, o.getId(), ProductoOcasion.ORIGEN_MANUAL)).toList());
        return relaciones.slugsDeProducto(productoId);
    }

    /**
     * Uso interno (flujo de autocompletado con IA, sin endpoint). Agrega ocasiones con origen IA: solo slugs
     * activos, nunca más de 3 en total por producto, no toca las ya fijadas (MANUAL o IA) y repetirla no
     * cambia nada (idempotente). Slugs desconocidos se ignoran.
     */
    @Transactional
    public List<String> asignarOcasionesIa(Long productoId, List<String> slugsSugeridos) {
        if (productoId == null || slugsSugeridos == null || slugsSugeridos.isEmpty()) return List.of();
        Set<String> slugs = new LinkedHashSet<>();
        for (String s : slugsSugeridos) {
            String n = normalizar(s);
            if (!n.isEmpty()) slugs.add(n);
        }
        if (slugs.isEmpty()) return List.of();
        Set<Long> yaAsignadas = relaciones.deProducto(productoId).stream()
            .map(ProductoOcasion::getOcasionId).collect(java.util.stream.Collectors.toSet());
        int cupo = MAX_POR_PRODUCTO - yaAsignadas.size();
        if (cupo > 0) {
            List<Ocasion> activas = ocasiones.findBySlugInAndActivoTrue(slugs);
            List<ProductoOcasion> nuevas = slugs.stream()
                .flatMap(sl -> activas.stream().filter(o -> o.getSlug().equals(sl)))
                .filter(o -> !yaAsignadas.contains(o.getId()))
                .limit(cupo)
                .map(o -> new ProductoOcasion(productoId, o.getId(), ProductoOcasion.ORIGEN_IA))
                .toList();
            if (!nuevas.isEmpty()) relaciones.saveAll(nuevas);
        }
        return relaciones.slugsDeProducto(productoId);
    }

    private static String normalizar(String s) {
        return s == null ? "" : s.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static int pagina(int p) { return Math.min(Math.max(p, 0), MAX_PAGINA); }

    private static int limite(int l) { return l < 1 ? LIMITE_DEFECTO : Math.min(l, LIMITE_MAXIMO); }
}
