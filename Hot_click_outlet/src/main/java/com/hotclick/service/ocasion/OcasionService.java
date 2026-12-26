package com.hotclick.service.ocasion;

import com.hotclick.dto.OcasionAdminDTO;
import com.hotclick.dto.OcasionAdminRequest;
import com.hotclick.dto.OcasionDTO;
import com.hotclick.dto.OcasionNegocioDTO;
import com.hotclick.dto.OcasionProductoDTO;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Ocasion;
import com.hotclick.model.Producto;
import com.hotclick.model.ProductoOcasion;
import com.hotclick.repository.OcasionRepository;
import com.hotclick.repository.ProductoOcasionRepository;
import com.hotclick.repository.ProductoRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    /** Ya existe una ocasión con ese slug (el controlador responde 409). */
    public static class OcasionDuplicadaException extends IllegalArgumentException {
        public OcasionDuplicadaException() { super("Ya existe una ocasión con ese slug"); }
    }

    /** Antes y después de la edición de las ocasiones de un producto, y su negocio, para la auditoría. */
    public record CambioOcasiones(List<String> antes, List<String> despues, Long empresaId) {}

    /** Antes y después de la edición de una ocasión, para la auditoría. */
    public record CambioOcasion(OcasionAdminDTO antes, OcasionAdminDTO despues) {}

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
        return OcasionMapeos.publicas(ocasiones.findByActivoTrueOrderByOrdenAscIdAsc());
    }

    /** Vacío si la ocasión no existe o está inactiva (el controlador responde 404). */
    @Transactional(readOnly = true)
    public Optional<Page<OcasionProductoDTO>> productos(String slug, int pagina, int limite) {
        Optional<Ocasion> o = ocasiones.findBySlugAndActivoTrue(OcasionMapeos.normalizar(slug));
        if (o.isEmpty()) return Optional.empty();
        return Optional.of(OcasionMapeos.productos(
            relaciones.productosPublicos(o.get().getId(), PageRequest.of(pagina(pagina), limite(limite)))));
    }

    @Transactional(readOnly = true)
    public Optional<Page<OcasionNegocioDTO>> negocios(String slug, int pagina, int limite) {
        Optional<Ocasion> o = ocasiones.findBySlugAndActivoTrue(OcasionMapeos.normalizar(slug));
        if (o.isEmpty()) return Optional.empty();
        return Optional.of(OcasionMapeos.negocios(
            relaciones.negociosPublicos(o.get().getId(), PageRequest.of(pagina(pagina), limite(limite)))));
    }

    /** Lista completa (activas e inactivas) para el administrador. */
    @Transactional(readOnly = true)
    public List<OcasionAdminDTO> listarTodas() {
        return OcasionMapeos.admin(ocasiones.findAllByOrderByOrdenAscIdAsc());
    }

    /** @throws OcasionDuplicadaException si el slug ya existe (también si dos altas llegan a la vez) */
    @Transactional
    public OcasionAdminDTO crear(OcasionAdminRequest r) {
        String slug = OcasionMapeos.normalizar(r.slug());
        if (slug.isEmpty()) throw new IllegalArgumentException("Slug requerido");
        if (ocasiones.existsBySlug(slug)) throw new OcasionDuplicadaException();
        Ocasion o = new Ocasion();
        o.setSlug(slug);
        aplicar(o, r);
        try {
            return OcasionMapeos.admin(ocasiones.save(o));
        } catch (DataIntegrityViolationException e) {
            throw new OcasionDuplicadaException();
        }
    }

    /** Edita nombres, ícono, orden y activa/desactiva. El slug no cambia. */
    @Transactional
    public CambioOcasion actualizar(Long id, OcasionAdminRequest r) {
        Ocasion o = ocasiones.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("Ocasión no encontrada"));
        OcasionAdminDTO antes = OcasionMapeos.admin(o);
        aplicar(o, r);
        return new CambioOcasion(antes, OcasionMapeos.admin(ocasiones.save(o)));
    }

    private static void aplicar(Ocasion o, OcasionAdminRequest r) {
        o.setNombreEs(r.nombreEs().trim());
        o.setNombreEn(r.nombreEn().trim());
        o.setNombrePt(r.nombrePt().trim());
        o.setIcono(r.icono() == null || r.icono().isBlank() ? null : r.icono().trim());
        if (r.orden() != null) o.setOrden(r.orden());
        if (r.activo() != null) o.setActivo(r.activo());
    }

    @Transactional(readOnly = true)
    public List<String> ocasionesDeProducto(Long productoId) {
        productos.findById(productoId).orElseThrow(() -> new RecursoNoEncontradoException("Producto no encontrado"));
        return relaciones.slugsDeProducto(productoId);
    }

    /**
     * El administrador fija (reemplaza) todas las ocasiones de un producto, origen MANUAL, y marca el producto
     * como revisado: la IA no vuelve a poner etiquetas aunque el administrador deje la lista vacía. Toma el
     * bloqueo de la fila del producto, así que no corre a la vez que otra edición o que la IA.
     *
     * @throws IllegalArgumentException si hay más de 3, repetidas o desconocidas/inactivas
     */
    @Transactional
    public CambioOcasiones fijarComoAdmin(Long productoId, List<String> slugsPedidos) {
        Producto producto = productos.findByIdForUpdate(productoId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Producto no encontrado"));
        Set<String> slugs = OcasionMapeos.slugsEstrictos(slugsPedidos, MAX_POR_PRODUCTO);

        List<Ocasion> encontradas = slugs.isEmpty() ? List.of() : ocasiones.findBySlugInAndActivoTrue(slugs);
        if (encontradas.size() != slugs.size()) throw new IllegalArgumentException("Ocasión desconocida");

        List<String> antes = relaciones.slugsDeProducto(productoId);
        relaciones.borrarDeProducto(productoId);
        relaciones.saveAll(OcasionMapeos.relaciones(productoId, encontradas, ProductoOcasion.ORIGEN_MANUAL));
        producto.setOcasionesRevisadas(true);
        Long empresaId = producto.getEmpresa() == null ? null : producto.getEmpresa().getId();
        return new CambioOcasiones(antes, relaciones.slugsDeProducto(productoId), empresaId);
    }

    /**
     * Uso interno (flujo de autocompletado con IA, sin endpoint). Agrega ocasiones con origen IA: solo slugs
     * activos, nunca más de 3 activas en total por producto, no toca las ya fijadas (MANUAL o IA) y repetirla no
     * cambia nada (idempotente). Slugs desconocidos se ignoran. Si el administrador ya revisó el producto no
     * agrega nada. Toma el bloqueo de la fila del producto.
     */
    @Transactional
    public List<String> asignarOcasionesIa(Long productoId, List<String> slugsSugeridos) {
        if (productoId == null || slugsSugeridos == null || slugsSugeridos.isEmpty()) return List.of();
        Set<String> slugs = OcasionMapeos.slugsTolerantes(slugsSugeridos);
        if (slugs.isEmpty()) return List.of();
        Producto producto = productos.findByIdForUpdate(productoId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Producto no encontrado"));
        if (!producto.isOcasionesRevisadas()) {
            Set<Long> yaAsignadas = OcasionMapeos.idsOcasion(relaciones.activasDeProducto(productoId));
            int cupo = MAX_POR_PRODUCTO - yaAsignadas.size();
            if (cupo > 0) {
                List<Ocasion> nuevas = OcasionMapeos.nuevasParaIa(slugs,
                    ocasiones.findBySlugInAndActivoTrue(slugs), yaAsignadas, cupo);
                if (!nuevas.isEmpty()) {
                    relaciones.saveAll(OcasionMapeos.relaciones(productoId, nuevas, ProductoOcasion.ORIGEN_IA));
                }
            }
        }
        return relaciones.slugsDeProducto(productoId);
    }

    private static int pagina(int p) { return Math.min(Math.max(p, 0), MAX_PAGINA); }

    private static int limite(int l) { return l < 1 ? LIMITE_DEFECTO : Math.min(l, LIMITE_MAXIMO); }
}
