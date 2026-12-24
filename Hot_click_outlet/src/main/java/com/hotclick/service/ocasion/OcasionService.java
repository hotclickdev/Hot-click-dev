package com.hotclick.service.ocasion;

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
import com.hotclick.security.CompanyScope;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Ocasiones: lectura pública acotada y fijación por el negocio dueño del producto. */
@Service
public class OcasionService {

    public static final int MAX_POR_PRODUCTO = 3;
    public static final int LIMITE_DEFECTO = 24;
    public static final int LIMITE_MAXIMO = 60;
    static final int MAX_PAGINA = 200;

    private final OcasionRepository ocasiones;
    private final ProductoOcasionRepository relaciones;
    private final ProductoRepository productos;
    private final CompanyScope companyScope;

    public OcasionService(OcasionRepository ocasiones, ProductoOcasionRepository relaciones,
                          ProductoRepository productos, CompanyScope companyScope) {
        this.ocasiones = ocasiones;
        this.relaciones = relaciones;
        this.productos = productos;
        this.companyScope = companyScope;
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

    /**
     * Fija (reemplaza) las ocasiones MANUAL de un producto. La pertenencia se valida con el mismo guard que la
     * edición de productos ({@link CompanyScope}); el tenant sale de la sesión, nunca del cliente.
     *
     * @throws IllegalArgumentException si hay más de 3, repetidas o desconocidas
     */
    @Transactional
    public List<String> fijar(Long productoId, List<String> slugsPedidos) {
        Producto p = productos.findById(productoId)
            .orElseThrow(() -> new RecursoNoEncontradoException("Producto no encontrado"));
        companyScope.assertCanAccessNullable(p.getEmpresaId());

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

    private static String normalizar(String s) {
        return s == null ? "" : s.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static int pagina(int p) { return Math.min(Math.max(p, 0), MAX_PAGINA); }

    private static int limite(int l) { return l < 1 ? LIMITE_DEFECTO : Math.min(l, LIMITE_MAXIMO); }
}
