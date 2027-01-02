package com.hotclick.controller;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.utils.Constants;

import com.hotclick.dto.BlogEntradaDatos;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.BlogEntrada;
import com.hotclick.repository.BlogEntradaRepository;
import com.hotclick.utils.InputSanitizer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDateTime;
import java.util.Locale;

@RestController
@RequestMapping("/api/blog")
public class BlogController {

    /** El blog es contenido global de la plataforma (sin negocio): solo el ADMIN lo gestiona. */
    private static final String SOLO_ADMIN = "hasRole('ADMIN')";
    private static final String SLUG_EN_USO = "El slug ya está en uso por otra entrada";
    private static final int MAX_SUFIJO = 50;

    @Autowired private BlogEntradaRepository repo;
    @Autowired private InputSanitizer sanitizer;
    @Autowired private com.hotclick.service.TextModerationService textModerationService;
    @Autowired(required = false) private com.hotclick.service.moderacion.ImagenUrlPermitida urlPermitida;

    /** Público — solo publicados */
    @GetMapping("/publico")
    public ResponseEntity<ResponseDTO> listarPublicos() {
        return ResponseEntity.ok(ResponseDTO.success("Blog",
            repo.findByPublicadoTrueAndEstadoOrderByFechaPublicacionDesc(1)));
    }

    @GetMapping("/publico/{slug}")
    public ResponseEntity<ResponseDTO> porSlug(@PathVariable String slug) {
        return repo.findBySlugAndEstado(slug, 1)
            .filter(e -> Boolean.TRUE.equals(e.getPublicado()))
            .map(e -> ResponseEntity.ok(ResponseDTO.success("Entrada", e)))
            .orElse(ResponseEntity.status(404).body(ResponseDTO.error("No encontrado")));
    }

    /** Admin — todas, incluye borradores */
    @GetMapping
    @PreAuthorize(SOLO_ADMIN)
    public ResponseEntity<ResponseDTO> listarTodas() {
        return ResponseEntity.ok(ResponseDTO.success("Blog", repo.findTop100ByEstadoOrderByFechaCreacionDesc(1)));
    }

    @GetMapping("/{id}")
    @PreAuthorize(SOLO_ADMIN)
    public ResponseEntity<ResponseDTO> obtener(@PathVariable Long id) {
        return repo.findById(id)
            .map(e -> ResponseEntity.ok(ResponseDTO.success("Entrada", e)))
            .orElse(ResponseEntity.status(404).body(ResponseDTO.error("No encontrado")));
    }

    @PostMapping
    @PreAuthorize(SOLO_ADMIN)
    public ResponseEntity<ResponseDTO> crear(@RequestBody BlogEntradaDatos datos) {
        if (tituloInvalido(datos)) return tituloVacio();
        if (!textoPermitido(datos))
            return ResponseEntity.badRequest().body(ResponseDTO.error("El contenido de la publicación no está permitido en la plataforma"));
        String slugPedido = slugSolicitado(datos);
        if (slugPedido != null && slugPedido.isEmpty()) return slugInvalido();
        BlogEntrada entrada = new BlogEntrada();
        copiarTexto(entrada, datos, slugPedido);
        if (entrada.getTitulo() == null || entrada.getTitulo().isBlank()) return tituloVacio();
        entrada.setPublicado(datos.publicado() == null ? Boolean.FALSE : datos.publicado());
        entrada.setFechaCreacion(LocalDateTime.now(Constants.ZONA_CR));
        entrada.setEstado(1);
        if (entrada.getSlug() == null || entrada.getSlug().isBlank()) {
            entrada.setSlug(slugLibre(slugify(entrada.getTitulo())));
        } else if (repo.existsBySlug(entrada.getSlug())) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(SLUG_EN_USO));
        }
        if (Boolean.TRUE.equals(entrada.getPublicado())) {
            entrada.setFechaPublicacion(LocalDateTime.now(Constants.ZONA_CR));
        }
        try {
            return ResponseEntity.ok(ResponseDTO.success("Creado", repo.save(entrada)));
        } catch (DataIntegrityViolationException dup) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(SLUG_EN_USO));
        }
    }

    @PutMapping("/{id}")
    @PreAuthorize(SOLO_ADMIN)
    public ResponseEntity<ResponseDTO> actualizar(@PathVariable Long id, @RequestBody BlogEntradaDatos datos) {
        if (tituloInvalido(datos)) return tituloVacio();
        if (!textoPermitido(datos))
            return ResponseEntity.badRequest().body(ResponseDTO.error("El contenido de la publicación no está permitido en la plataforma"));
        String slugPedido = slugSolicitado(datos);
        if (slugPedido != null && slugPedido.isEmpty()) return slugInvalido();
        BlogEntrada e = repo.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("No encontrado"));
        boolean wasDraft = !Boolean.TRUE.equals(e.getPublicado());
        copiarTexto(e, datos, slugPedido);
        if (e.getTitulo() == null || e.getTitulo().isBlank()) return tituloVacio();
        if (slugPedido != null && repo.existsBySlugAndIdNot(e.getSlug(), id))
            return ResponseEntity.badRequest().body(ResponseDTO.error(SLUG_EN_USO));
        if (datos.publicado() != null) e.setPublicado(datos.publicado());
        if (Boolean.TRUE.equals(datos.publicado()) && wasDraft) {
            e.setFechaPublicacion(LocalDateTime.now(Constants.ZONA_CR));
        }
        try {
            return ResponseEntity.ok(ResponseDTO.success("Actualizado", repo.save(e)));
        } catch (DataIntegrityViolationException dup) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(SLUG_EN_USO));
        }
    }

    private boolean tituloInvalido(BlogEntradaDatos datos) {
        return datos.titulo() == null || datos.titulo().isBlank();
    }

    private ResponseEntity<ResponseDTO> tituloVacio() {
        return ResponseEntity.badRequest().body(ResponseDTO.error("El título es obligatorio"));
    }

    private boolean textoPermitido(BlogEntradaDatos datos) {
        return textModerationService.moderar(datos.titulo(), datos.resumen(), datos.contenido()).safe();
    }

    /** Slug pedido ya sanitizado y limitado; null si no se pidió, "" si lo pedido no dejó nada válido. */
    private String slugSolicitado(BlogEntradaDatos datos) {
        if (datos.slug() == null || datos.slug().isBlank()) return null;
        String limpio = limitar(sanitizer.cleanSlug(datos.slug()));
        return limpio.isBlank() ? "" : limpio;
    }

    private ResponseEntity<ResponseDTO> slugInvalido() {
        return ResponseEntity.badRequest().body(ResponseDTO.error("El slug no es válido"));
    }

    private void copiarTexto(BlogEntrada e, BlogEntradaDatos datos, String slugPedido) {
        e.setTitulo(datos.titulo() == null ? null : sanitizer.cleanWithLimit(datos.titulo(), 200));
        e.setResumen(datos.resumen() == null ? null : sanitizer.cleanWithLimit(datos.resumen(), 400));
        e.setContenido(datos.contenido() == null ? null : sanitizer.cleanRichText(datos.contenido()));
        String img = datos.imagenUrl() == null || urlPermitida == null ? datos.imagenUrl()
            : urlPermitida.validar(datos.imagenUrl(), e.getImagenUrl());
        e.setImagenUrl(img == null ? null : sanitizer.cleanWithLimit(img, 500));
        if (slugPedido != null) e.setSlug(slugPedido);
    }

    private String conSufijo(String slug, String sufijo) {
        return slug.substring(0, Math.min(slug.length(), 220 - sufijo.length())) + sufijo;
    }

    private String limitar(String slug) {
        if (slug == null) return "";
        return slug.length() > 220 ? slug.substring(0, 220) : slug;
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(SOLO_ADMIN)
    public ResponseEntity<ResponseDTO> eliminar(@PathVariable Long id) {
        BlogEntrada e = repo.findById(id).orElseThrow(() -> new RecursoNoEncontradoException("No encontrado"));
        e.setEstado(0);
        repo.save(e);
        return ResponseEntity.ok(ResponseDTO.success("Eliminado", null));
    }

    private String slugify(String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.ROOT)
            .replaceAll("[áàäâ]", "a").replaceAll("[éèëê]", "e")
            .replaceAll("[íìïî]", "i").replaceAll("[óòöô]", "o")
            .replaceAll("[úùüû]", "u").replaceAll("[ñ]", "n")
            .replaceAll("[^a-z0-9\\s-]", "")
            .replaceAll("\\s+", "-")
            .replaceAll("-+", "-")
            .replaceAll("(^-)|(-$)", "");
    }

    private String slugLibre(String base) {
        // Se trunca antes de consultar: lo que se guarda es lo que se comprueba.
        String limpio = limitar(base == null || base.isBlank() ? "entrada" : base);
        if (!repo.existsBySlug(limpio)) return limpio;
        for (int n = 2; n <= MAX_SUFIJO; n++) {
            String candidato = conSufijo(limpio, "-" + n);
            if (!repo.existsBySlug(candidato)) return candidato;
        }
        return conSufijo(limpio, "-" + System.currentTimeMillis());
    }
}
