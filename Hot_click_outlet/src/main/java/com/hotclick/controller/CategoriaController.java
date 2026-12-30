package com.hotclick.controller;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.Categoria;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.UsuarioRepository;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.producto.CategoriaCatalogoQueries;
import com.hotclick.service.producto.CategoriaPublicaService;
import com.hotclick.service.producto.CategoriaSlugs;
import com.hotclick.utils.Constants;
import com.hotclick.utils.InputSanitizer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;


@RestController
@RequestMapping("/api/categorias")
public class CategoriaController {

    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private EmpresaRepository   empresaRepository;
    @Autowired private UsuarioRepository   usuarioRepository;
    @Autowired private CompanyScope        companyScope;
    @Autowired private InputSanitizer      sanitizer;
    @Autowired private CategoriaCatalogoQueries categoriaCatalogoQueries;
    @Autowired private CategoriaPublicaService  categoriaPublicaService;

    // Sin @Cacheable: el resultado varía según el usuario autenticado (empresa) vs público.
    // Cachear con clave única causaría que un usuario contamine el caché del otro.
    @GetMapping
    public ResponseEntity<ResponseDTO> listar() {
        Long empresaId = companyScope.getCurrentEmpresaId();
        // Incluye las categorías propias del negocio (legado, de antes de que la creación
        // pasara a ser exclusiva de ADMIN) más las globales (empresa = NULL) creadas por ADMIN.
        // tenant-global-ok: sin empresa devuelve solo las categorías públicas (dato público)
        var cats = empresaId != null
            ? categoriaRepository.findByEmpresaIdOrNoEmpresaAndEstado(empresaId, Constants.ESTADO_ACTIVO)
            : categoriaRepository.findPublicasByEstado(Constants.ESTADO_ACTIVO);
        return ResponseEntity.ok(ResponseDTO.success("Categorías", cats));
    }

    @Cacheable(value = "categorias-publicas", key = "'public'", sync = true)
    @GetMapping("/publicas")
    public ResponseEntity<ResponseDTO> listarPublicas() {
        var cats = categoriaRepository.findPublicasByEstado(Constants.ESTADO_ACTIVO);
        return ResponseEntity.ok(ResponseDTO.success("Categorías", cats));
    }

    @GetMapping("/publicas/con-productos")
    public ResponseEntity<ResponseDTO> listarConProductos() {
        return ResponseEntity.ok(ResponseDTO.success("Categorías con productos",
            categoriaCatalogoQueries.categoriasConProductos()));
    }

    /** Página /categoria/{slug}: totales y negocios (con tope). Los productos van por GET /api/productos?categoria=. */
    @GetMapping("/publicas/{slug}")
    public ResponseEntity<ResponseDTO> obtenerPublica(@PathVariable String slug) {
        return categoriaPublicaService.porSlug(slug)
            .map(categoria -> ResponseEntity.ok(ResponseDTO.success("Categoría", categoria)))
            .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(ResponseDTO.error("Categoría no encontrada")));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'EMPRENDEDOR')")
    @CacheEvict(value = {"categorias", "categorias-publicas"}, allEntries = true)
    @PostMapping
    public ResponseEntity<ResponseDTO> crear(
            @RequestBody Map<String, String> body,
            @AuthenticationPrincipal UserDetails ud) {
        try {
            if (body.get("nombreCategoria") == null || body.get("nombreCategoria").isBlank())
                return ResponseEntity.badRequest().body(ResponseDTO.error("El nombre es obligatorio"));

            Categoria cat = new Categoria();
            cat.setNombreCategoria(sanitizer.cleanWithLimit(body.get("nombreCategoria"), 150));
            cat.setDescripcion(sanitizer.cleanWithLimit(body.getOrDefault("descripcion", ""), 500));
            if (body.get("icono") != null) cat.setIcono(sanitizer.cleanWithLimit(body.get("icono"), 20));
            cat.setEstado(Constants.ESTADO_ACTIVO);
            asignarAlcance(cat);
            CategoriaSlugs.asegurar(cat, categoriaRepository);
            cat.setAdminCliente(
                usuarioRepository.findByCorreo(ud.getUsername())
                    .orElseThrow(() -> new RecursoNoEncontradoException("Admin no encontrado"))
            );
            String padreIdStr = body.get("padreId");
            if (padreIdStr != null && !padreIdStr.isBlank()) {
                cat.setCategoriaPadre(resolverPadre(padreIdStr, cat));
            }
            return ResponseEntity.ok(ResponseDTO.success("Categoría creada", categoriaRepository.save(cat)));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'EMPRENDEDOR')")
    @Transactional
    @CacheEvict(value = {"categorias", "categorias-publicas"}, allEntries = true)
    @PostMapping("/bulk")
    public ResponseEntity<ResponseDTO> importarBulk(
            @RequestBody List<Map<String, String>> items,
            @AuthenticationPrincipal UserDetails ud) {
        var admin = usuarioRepository.findByCorreo(ud.getUsername())
            .orElseThrow(() -> new RecursoNoEncontradoException("Admin no encontrado"));
        List<Categoria> batch = new ArrayList<>();
        Set<String> slugs = new HashSet<>();
        for (Map<String, String> item : items) {
            String nombre = item.get("nombreCategoria");
            if (nombre == null || nombre.isBlank()) continue;
            Categoria cat = new Categoria();
            cat.setNombreCategoria(sanitizer.cleanWithLimit(nombre, 150));
            cat.setDescripcion(sanitizer.cleanWithLimit(item.getOrDefault("descripcion", ""), 500));
            cat.setEstado(Constants.ESTADO_ACTIVO);
            asignarAlcance(cat);
            CategoriaSlugs.asegurar(cat, categoriaRepository, slugs);
            cat.setAdminCliente(admin);
            batch.add(cat);
        }
        categoriaRepository.saveAll(batch);
        return ResponseEntity.ok(ResponseDTO.success("Importadas: " + batch.size() + " categorías", Map.of("ok", batch.size())));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'EMPRENDEDOR')")
    @CacheEvict(value = {"categorias", "categorias-publicas"}, allEntries = true)
    @PutMapping("/{id}")
    public ResponseEntity<ResponseDTO> actualizar(
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        try {
            Categoria cat = categoriaRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Categoría no encontrada"));
            companyScope.assertCanAccessNullable(cat.getEmpresaId());
            if (body.get("nombreCategoria") != null && !body.get("nombreCategoria").isBlank())
                cat.setNombreCategoria(sanitizer.cleanWithLimit(body.get("nombreCategoria"), 150));
            if (body.get("descripcion") != null)
                cat.setDescripcion(sanitizer.cleanWithLimit(body.get("descripcion"), 500));
            if (body.containsKey("icono"))
                cat.setIcono(body.get("icono") != null ? sanitizer.cleanWithLimit(body.get("icono"), 20) : null);
            CategoriaSlugs.asegurar(cat, categoriaRepository);
            if (body.containsKey("padreId")) {
                String padreIdStr = body.get("padreId");
                if (padreIdStr == null || padreIdStr.isBlank()) {
                    cat.setCategoriaPadre(null);
                } else {
                    cat.setCategoriaPadre(resolverPadre(padreIdStr, cat));
                }
            }
            return ResponseEntity.ok(ResponseDTO.success("Categoría actualizada", categoriaRepository.save(cat)));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'EMPRENDEDOR')")
    @CacheEvict(value = {"categorias", "categorias-publicas"}, allEntries = true)
    @DeleteMapping("/{id}")
    public ResponseEntity<ResponseDTO> eliminar(@PathVariable Long id) {
        try {
            Categoria cat = categoriaRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Categoría no encontrada"));
            companyScope.assertCanAccessNullable(cat.getEmpresaId());
            cat.setEstado(Constants.ESTADO_INACTIVO);
            categoriaRepository.save(cat);
            return ResponseEntity.ok(ResponseDTO.success("Categoría eliminada", null));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    /**
     * Resuelve la categoría padre: debe existir y ser global o del mismo negocio que la categoría.
     * Inexistente y de otro negocio dan el mismo error, para no revelar qué ids existen.
     */
    private Categoria resolverPadre(String padreIdStr, Categoria cat) {
        Categoria padre = categoriaRepository.findById(Long.parseLong(padreIdStr.trim()))
            .orElseThrow(() -> new RecursoNoEncontradoException("Categoría padre no encontrada"));
        if (padre.getEmpresaId() != null && !padre.getEmpresaId().equals(cat.getEmpresaId())) {
            throw new RecursoNoEncontradoException("Categoría padre no encontrada");
        }
        return padre;
    }

    /** ADMIN: categoría global. EMPRENDEDOR: atada a su empresa. */
    private void asignarAlcance(Categoria cat) {
        Long empresaId = companyScope.getCurrentEmpresaId();
        if (empresaId != null) {
            cat.setEmpresa(empresaRepository.getReferenceById(empresaId));
            return;
        }
        if (!companyScope.isAdminIT()) {
            throw new TenantAccessDeniedException("Sin empresa activa para crear la categoría");
        }
        cat.setEmpresa(null);
    }
}
