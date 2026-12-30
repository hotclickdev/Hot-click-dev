package com.hotclick.controller;

import com.hotclick.controller.producto.ProductoCatalogHandler;
import com.hotclick.controller.producto.ProductoWriteHandler;
import com.hotclick.dto.ProductoRequestDTO;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.service.producto.CatalogoFiltros;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;


@RestController
@RequestMapping("/api/productos")
public class ProductoController {

    /** Tope del bulk; el handler responde lo mismo si llega más. */
    static final int MAX_BULK_IMPORT = 200;

    @Autowired private ProductoCatalogHandler catalogHandler;
    @Autowired private ProductoWriteHandler   writeHandler;

    /**
     * Catálogo público paginado (hasta 50 por página). Con solo {@code page}, {@code size} y {@code categoria} responde
     * como siempre; el resto es opcional: {@code marcaId}, {@code tienda} (slug), {@code max} (colones),
     * {@code sort} (disponibles, featured, price_asc, price_desc, name) y {@code agrupar} (una fila por grupo de variantes).
     */
    @GetMapping
    public ResponseEntity<ResponseDTO> listarProductos(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String categoria,
            @RequestParam(required = false) Long marcaId,
            @RequestParam(required = false) String tienda,
            @RequestParam(required = false) Integer max,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "false") boolean agrupar) {
        var filtros = new CatalogoFiltros(null, marcaId, tienda, max, CatalogoFiltros.Orden.desde(sort), agrupar);
        if (!filtros.soloCatalogoBase()) return catalogHandler.listarFiltrados(categoria, filtros, page, size);
        if (categoria != null) return catalogHandler.listarPorCategoria(categoria, page, size);
        return catalogHandler.listarProductos(page, size);
    }

    @GetMapping("/admin/todos")
    public ResponseEntity<ResponseDTO> listarTodosAdmin(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {
        return catalogHandler.listarTodosAdmin(page, size);
    }

    @GetMapping("/pos/categorias")
    public ResponseEntity<ResponseDTO> categoriasPOS() {
        return catalogHandler.categoriasPOS();
    }

    @GetMapping("/pos/categoria/{catId}")
    public ResponseEntity<ResponseDTO> porCategoriaPOS(@PathVariable Long catId) {
        return catalogHandler.porCategoriaPOS(catId);
    }

    @GetMapping("/buscar")
    public ResponseEntity<ResponseDTO> buscar(@RequestParam String q) {
        return catalogHandler.buscar(q);
    }

    @GetMapping("/{id}/kardex")
    public ResponseEntity<ResponseDTO> kardex(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return catalogHandler.kardex(id, page, size);
    }

    @GetMapping("/destacados")
    public ResponseEntity<ResponseDTO> listarDestacados() {
        return catalogHandler.listarDestacados();
    }

    @GetMapping("/carrusel")
    public ResponseEntity<ResponseDTO> listarCarrusel() {
        return catalogHandler.listarCarrusel();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/{id}/carrusel")
    public ResponseEntity<ResponseDTO> toggleCarrusel(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        return writeHandler.toggleCarrusel(id, body);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/{id}/destacado")
    public ResponseEntity<ResponseDTO> toggleDestacado(
            @PathVariable Long id,
            @RequestBody Map<String, Boolean> body) {
        return writeHandler.toggleDestacado(id, body);
    }

    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    @PatchMapping("/{id}/visibilidad-catalogo")
    public ResponseEntity<ResponseDTO> toggleVisibleCatalogo(
            @PathVariable Long id,
            @RequestBody Map<String, Boolean> body) {
        return writeHandler.toggleVisibleCatalogo(id, body);
    }

    @GetMapping("/{id}/recomendaciones")
    public ResponseEntity<ResponseDTO> recomendaciones(
            @PathVariable Long id,
            @RequestParam(defaultValue = "6") int limit) {
        return catalogHandler.recomendaciones(id, limit);
    }

    @GetMapping("/marca/{marcaId}")
    public ResponseEntity<ResponseDTO> listarPorMarca(
            @PathVariable Long marcaId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        return catalogHandler.listarPorMarca(marcaId, page, size);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ResponseDTO> obtenerProducto(@PathVariable Long id) {
        return catalogHandler.obtenerProducto(id);
    }

    @GetMapping("/{id}/variantes")
    public ResponseEntity<ResponseDTO> obtenerVariantes(@PathVariable Long id) {
        return catalogHandler.obtenerVariantes(id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ResponseDTO> crearProducto(
            @RequestBody @Valid ProductoRequestDTO dto,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @RequestParam(required = false) Long empresaId) {
        return writeHandler.crearProducto(dto, idempotencyKey, empresaId);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ResponseDTO> actualizarProducto(
            @PathVariable Long id,
            @RequestBody @Valid ProductoRequestDTO dto) {
        return writeHandler.actualizarProducto(id, dto);
    }

    @PostMapping("/archivar-sin-stock")
    @Transactional
    public ResponseEntity<ResponseDTO> archivarSinStock() {
        return writeHandler.archivarSinStock();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/ajustar-precios")
    @Transactional
    public ResponseEntity<ResponseDTO> ajustarPrecios(@RequestBody Map<String, Double> body) {
        return writeHandler.ajustarPrecios(body);
    }

    @PostMapping("/bulk")
    public ResponseEntity<ResponseDTO> importarBulk(
            @RequestBody @Size(max = MAX_BULK_IMPORT, message = "El bulk acepta entre 1 y 200 productos por lote")
            List<ProductoRequestDTO> dtos) {
        // Sin @Valid por elemento: cada fila se valida en el servicio y una mala no rechaza el lote.
        return writeHandler.importarBulk(dtos);
    }

    @PostMapping("/imagen")
    public ResponseEntity<ResponseDTO> subirImagen(@RequestParam("file") MultipartFile file,
                                                   @RequestParam(value = "thumb", required = false) MultipartFile thumb) {
        return writeHandler.subirImagen(file, thumb);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ResponseDTO> eliminarProducto(@PathVariable Long id) {
        return writeHandler.eliminarProducto(id);
    }

    @PatchMapping("/{id}/oferta")
    public ResponseEntity<ResponseDTO> aplicarOferta(@PathVariable Long id,
                                                      @RequestBody Map<String, Object> body) {
        return writeHandler.aplicarOferta(id, body);
    }

    @PostMapping("/oferta/categoria/{categoriaId}")
    @Transactional
    public ResponseEntity<ResponseDTO> aplicarOfertaCategoria(@PathVariable Long categoriaId,
                                                               @RequestBody Map<String, Object> body) {
        return writeHandler.aplicarOfertaCategoria(categoriaId, body);
    }

    @GetMapping("/en-oferta")
    public ResponseEntity<ResponseDTO> enOferta() {
        return catalogHandler.enOferta();
    }
}
