package com.hotclick.controller.producto;

import com.hotclick.service.contacto.ContactoTextoPublico;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Producto;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.ProductoService;
import com.hotclick.service.StockService;
import com.hotclick.service.producto.CatalogoFiltros;
import com.hotclick.service.producto.ProductoAccessGuard;
import com.hotclick.service.catalogo.ChatSearchTerms;
import com.hotclick.utils.Constants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Endpoints de lectura del catálogo de productos.
 * Extraído bit-idéntico de ProductoController — no cambia comportamiento.
 */
@Component
public class ProductoCatalogHandler {

    private static final int MAX_PAGE_SIZE        = 100;
    private static final int MAX_PAGE_SIZE_PUBLIC =  50;
    private static final int MAX_PAGE_PUBLIC = 10_000;

    /** Mensaje 404 uniforme: «no existe» y «de otra empresa» responden igual (QA g0418362). */
    private static final String MSG_PRODUCTO_NO_ENCONTRADO = "Producto no encontrado";

    @Autowired private ProductoService     productoService;
    @Autowired private ProductoRepository  productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private CompanyScope        companyScope;
    @Autowired private StockService        stockService;
    @Autowired private ProductoAccessGuard productoAccessGuard;
    @Autowired private com.hotclick.security.VisibilidadEmpleado visibilidadEmpleado;
    @Autowired private ContactoTextoPublico contactoTexto;
    @Autowired private com.hotclick.service.producto.CategoriaPublicaService categoriaPublica;
    @Autowired(required = false) private com.hotclick.service.producto.ProductoCatalogQueries catalogQueries;

    /**
     * Endpoints POS sin negocio en sesión: 403 con texto genérico. Antes era 400 "Empresa requerida en el contexto",
     * que contaba detalles internos (QA 2026-11-30, M11).
     */
    private static ResponseEntity<ResponseDTO> sinAccesoPos() {
        return ResponseEntity.status(org.springframework.http.HttpStatus.FORBIDDEN)
            .body(ResponseDTO.error("No tenés acceso a este recurso."));
    }

    public ResponseEntity<ResponseDTO> listarProductos(int page, int size) {
        var pageable  = PageRequest.of(Math.max(0, page), Math.min(size, MAX_PAGE_SIZE_PUBLIC));
        // VIS-3a: endpoint público (home, buscador, carrito). Siempre el catálogo público, también con JWT de vendedor;
        // la gestión de un negocio usa /admin/todos.
        // tenant-global-ok: catálogo público filtrado (visible_catalogo + negocio ACTIVO y visible)
        var productos = productoService.listarTodosActivos(pageable);
        return ResponseEntity.ok(ResponseDTO.success("Productos obtenidos", productos));
    }

    /** Catálogo público de una sola categoría ({@code GET /api/productos?categoria=slug}), con el mismo gate y tope. */
    public ResponseEntity<ResponseDTO> listarPorCategoria(String slug, int page, int size) {
        var pageable = PageRequest.of(Math.max(0, page), Math.clamp(size, 1, MAX_PAGE_SIZE_PUBLIC));
        // tenant-global-ok: catálogo público filtrado (visible_catalogo + negocio ACTIVO y visible)
        return categoriaPublica.resumen(slug)
            .map(c -> ResponseEntity.ok(ResponseDTO.success("Productos de la categoría",
                productoService.listarPorCategoria(c.id(), pageable))))
            .orElseGet(() -> ResponseEntity.status(404).body(ResponseDTO.error("Categoría no encontrada")));
    }

    /**
     * Página del catálogo público con filtros y orden en el servidor. La categoría llega por slug (inexistente = 404);
     * el resto viene en {@code filtros}. Página y tamaño fuera de rango se sanean, no dan error.
     */
    public ResponseEntity<ResponseDTO> listarFiltrados(String categoria, CatalogoFiltros filtros, int page, int size) {
        CatalogoFiltros completos = filtros;
        if (categoria != null) {
            var encontrada = categoriaPublica.resumen(categoria);
            if (encontrada.isEmpty()) {
                return ResponseEntity.status(404).body(ResponseDTO.error("Categoría no encontrada"));
            }
            completos = new CatalogoFiltros(encontrada.get().id(), filtros.marcaId(), filtros.tienda(),
                filtros.precioMax(), filtros.orden(), filtros.agruparVariantes());
        }
        var pageable = PageRequest.of(Math.clamp(page, 0, MAX_PAGE_PUBLIC), tamanoPagina(size));
        // tenant-global-ok: catálogo público filtrado (visible_catalogo + negocio ACTIVO y visible)
        return ResponseEntity.ok(ResponseDTO.success("Productos obtenidos",
            productoService.listarFiltrados(completos, pageable)));
    }

    public ResponseEntity<ResponseDTO> listarTodosAdmin(int page, int size) {
        // Gestión: sin empresa → 403 EMPRESA_REQUERIDA (nunca el catálogo global con costos).
        Long empresaId = companyScope.requireEmpresaIdOrAdmin();
        var pageable = PageRequest.of(Math.max(0, page), Math.min(size, MAX_PAGE_SIZE));
        // tenant-global-ok: empresaId de requireEmpresaIdOrAdmin: null solo ADMIN
        var productos = empresaId != null
            ? productoRepository.findByEmpresaIdAndEstado(empresaId, Constants.ESTADO_ACTIVO, pageable)
            : productoService.listarTodosActivos(pageable);
        return ResponseEntity.ok(ResponseDTO.success("Productos obtenidos", productos));
    }

    /** POS: categorías con productos de este negocio, no las del marketplace entero. */
    public ResponseEntity<ResponseDTO> categoriasPOS() {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) {
            return sinAccesoPos();
        }
        var cats = categoriaRepository.findConProductosDeEmpresa(empresaId, Constants.ESTADO_ACTIVO);
        return ResponseEntity.ok(ResponseDTO.success("OK", cats));
    }

    /** POS: productos por categoría dentro de la empresa. */
    public ResponseEntity<ResponseDTO> porCategoriaPOS(Long catId) {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) {
            return sinAccesoPos();
        }
        var productos = productoRepository.findByCategoriaIdAndEmpresaId(catId, empresaId);
        return ResponseEntity.ok(ResponseDTO.success("OK", productos));
    }

    /** Búsqueda POS: por nombre, SKU o barcode dentro de la empresa. */
    public ResponseEntity<ResponseDTO> buscar(String q) {
        Long empresaId = companyScope.getCurrentEmpresaIdOrOwn();
        if (empresaId == null) {
            return sinAccesoPos();
        }
        if (q == null || q.isBlank()) {
            return ResponseEntity.ok(ResponseDTO.success("OK", List.of()));
        }
        var pageable = PageRequest.of(0, 30);
        var resultados = productoRepository.buscarPorTextoOCodigoEnEmpresa(
            ChatSearchTerms.quitarComodinesLike(q.trim()), empresaId, pageable);
        return ResponseEntity.ok(ResponseDTO.success("OK", resultados));
    }

    /** Kardex: historial paginado de movimientos de stock de un producto (tope de size en el servicio). */
    public ResponseEntity<ResponseDTO> kardex(Long id, int page, int size) {
        try {
            productoAccessGuard.assertCanAccessProducto(id);
            if (visibilidadEmpleado.oculta(productoRepository.findEmpresaIdById(id).orElse(null),
                    com.hotclick.security.VisibilidadEmpleado.Dato.EXISTENCIAS)) {
                return ResponseEntity.status(403).body(ResponseDTO.error("No tenés acceso a este recurso."));
            }
            var movimientos = stockService.historialPorProducto(id, page, size).getContent();
            return ResponseEntity.ok(ResponseDTO.success("OK", movimientos));
        } catch (com.hotclick.exception.RecursoNoEncontradoException e) {
            // QA g0418362: «no existe» y «de otra empresa» dan el mismo 404 (no revela si el id existe).
            return ResponseEntity.status(404).body(ResponseDTO.error(MSG_PRODUCTO_NO_ENCONTRADO));
        } catch (com.hotclick.exception.TenantAccessDeniedException e) {
            return ResponseEntity.status(404).body(ResponseDTO.error(MSG_PRODUCTO_NO_ENCONTRADO));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.GENERICO));
        }
    }

    public ResponseEntity<ResponseDTO> listarDestacados() {
        HttpHeaders headers = new HttpHeaders();
        headers.setCacheControl(CacheControl.maxAge(60, TimeUnit.SECONDS).cachePublic());
        return ResponseEntity.ok().headers(headers)
                .body(ResponseDTO.success("Destacados obtenidos", productoService.listarDestacados()));
    }

    public ResponseEntity<ResponseDTO> listarCarrusel() {
        HttpHeaders headers = new HttpHeaders();
        headers.setCacheControl(CacheControl.maxAge(60, TimeUnit.SECONDS).cachePublic());
        return ResponseEntity.ok().headers(headers)
                .body(ResponseDTO.success("Carrusel obtenido", productoService.listarCarrusel()));
    }

    public ResponseEntity<ResponseDTO> recomendaciones(Long id, int limit) {
        return ResponseEntity.ok(ResponseDTO.success("Recomendaciones obtenidas",
                productoService.getRecomendaciones(id, tamanoPagina(limit))));
    }

    /** Tamaño saneado: fuera de rango no da 500, vuelve al valor por defecto (12) o al tope. */
    static int tamanoPagina(int size) {
        return size <= 0 ? 12 : Math.min(size, MAX_PAGE_SIZE_PUBLIC);
    }

    public ResponseEntity<ResponseDTO> listarPorMarca(Long marcaId, int page, int size) {
        var productos = productoService.listarPorMarca(marcaId, PageRequest.of(Math.max(0, Math.min(page, MAX_PAGE_PUBLIC)), tamanoPagina(size)));
        return ResponseEntity.ok(ResponseDTO.success("Productos por marca", productos));
    }

    public ResponseEntity<ResponseDTO> obtenerProducto(Long id) {
        try {
            Producto producto = productoService.buscarPorId(id);
            productoAccessGuard.assertCanAccessProductoDetalle(producto);
            // La ficha muestra el mismo nombre de vendedor que la tienda (nunca la bodega interna).
            if (catalogQueries != null) {
                try { catalogQueries.poblarVendedorFicha(producto); } catch (RuntimeException ignored) { /* la ficha sale igual */ }
            }
            return ResponseEntity.ok(ResponseDTO.success("Producto encontrado", producto));
        } catch (com.hotclick.exception.TenantAccessDeniedException e) {
            return ResponseEntity.status(403).body(ResponseDTO.error("Acceso denegado"));
        } catch (Exception e) {
            return ResponseEntity.status(404).body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    /** Otros colores/variantes de la misma pieza — para el selector de swatches en el detalle. */
    public ResponseEntity<ResponseDTO> obtenerVariantes(Long id) {
        Producto base;
        try {
            base = productoService.buscarPorId(id);
            // Re-QA área 3: mismo guard que el detalle (borrado/oculto/negocio no público → 404).
            productoAccessGuard.assertCanAccessProductoDetalle(base);
        } catch (com.hotclick.exception.TenantAccessDeniedException e) {
            return ResponseEntity.status(403).body(ResponseDTO.error("Acceso denegado"));
        } catch (com.hotclick.exception.RecursoNoEncontradoException e) {
            // Solo «no encontrado» (buscarPorId o el guard) es 404; otro error sigue al handler global.
            return ResponseEntity.status(404).body(ResponseDTO.error(MSG_PRODUCTO_NO_ENCONTRADO));
        }
        if (base.getGrupoVarianteId() == null) {
            return ResponseEntity.ok(ResponseDTO.success("Sin variantes", java.util.List.of()));
        }
        // VIS-3b: los hermanos del swatch siguen el mismo gate que el catálogo público y el negocio de la ficha;
        // dueño o ADMIN conservan el selector aunque su negocio aún no sea público (el guard ya los dejó ver la ficha).
        var variantes = productoAccessGuard.esGestorDelProducto(base)
            ? productoRepository.findVariantesDelGrupo(base.getGrupoVarianteId(), base.getEmpresaId())
            : productoRepository.findVariantesPublicasDelGrupo(base.getGrupoVarianteId(), base.getEmpresaId());
        var hermanos = variantes
            .stream()
            .map(p -> {
                java.util.Map<String, Object> fila = new java.util.HashMap<>(java.util.Map.of(
                    "id", p.getId(),
                    // Plan sin contacto directo: sin teléfonos, correos ni enlaces externos (ContactoTextoPublico).
                    "nombreProducto", contactoTexto.texto(p.getEmpresaId(), p.getNombreProducto()),
                    "colorVariante", p.getColorVariante() != null ? contactoTexto.texto(p.getEmpresaId(), p.getColorVariante()) : "",
                    "talla", p.getTalla() != null ? contactoTexto.texto(p.getEmpresaId(), p.getTalla()) : "",
                    "imagenPrincipalUrl", p.getImagenPrincipalUrl() != null ? p.getImagenPrincipalUrl() : "",
                    "precioVenta", p.getPrecioVenta()));
                if (!visibilidadEmpleado.oculta(p, com.hotclick.security.VisibilidadEmpleado.Dato.EXISTENCIAS)) {
                    fila.put("stock", p.getStock());
                }
                return fila;
            })
            .toList();
        return ResponseEntity.ok(ResponseDTO.success("Variantes", hermanos));
    }

    /** Productos en oferta — público */
    public ResponseEntity<ResponseDTO> enOferta() {
        try {
            Long empresaId = companyScope.getCurrentEmpresaId();
            List<Producto> lista = productoService.listarEnOferta(empresaId);
            return ResponseEntity.ok(ResponseDTO.success("Ofertas", lista));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }
}
