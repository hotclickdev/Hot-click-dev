package com.hotclick.controller;

import com.hotclick.dto.OcasionDTO;
import com.hotclick.service.ocasion.OcasionService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** Ocasiones públicas (solo lectura, sin JWT). Productos y negocios con las mismas reglas del catálogo público. */
@RestController
@RequestMapping("/api/public/ocasiones")
public class OcasionesPublicController {

    private final OcasionService servicio;

    public OcasionesPublicController(OcasionService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public ResponseEntity<List<OcasionDTO>> listar() {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePublic())
            .body(servicio.listarActivas());
    }

    @GetMapping("/{slug}/productos")
    public ResponseEntity<?> productos(@PathVariable String slug,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "24") int size) {
        return servicio.productos(slug, page, size)
            .<ResponseEntity<?>>map(p -> ResponseEntity.ok(p))
            .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{slug}/negocios")
    public ResponseEntity<?> negocios(@PathVariable String slug,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "24") int size) {
        return servicio.negocios(slug, page, size)
            .<ResponseEntity<?>>map(p -> ResponseEntity.ok(p))
            .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
