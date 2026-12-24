package com.hotclick.controller;

import com.hotclick.dto.OcasionesProductoRequest;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.exception.TenantAccessDeniedException;
import com.hotclick.service.ocasion.OcasionService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** El negocio fija las ocasiones (máx. 3) de SU producto. */
@RestController
@RequestMapping("/api/productos")
public class ProductoOcasionController {

    private final OcasionService servicio;

    public ProductoOcasionController(OcasionService servicio) {
        this.servicio = servicio;
    }

    @PutMapping("/{id}/ocasiones")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<?> fijar(@PathVariable Long id, @RequestBody @Valid OcasionesProductoRequest body) {
        try {
            List<String> slugs = servicio.fijar(id, body.slugs());
            return ResponseEntity.ok(Map.of("slugs", slugs));
        } catch (RecursoNoEncontradoException | TenantAccessDeniedException e) {
            // Producto ajeno = mismo 404 que inexistente: no confirma que el id existe.
            return ResponseEntity.status(404).body(Map.of("error", "Producto no encontrado"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
