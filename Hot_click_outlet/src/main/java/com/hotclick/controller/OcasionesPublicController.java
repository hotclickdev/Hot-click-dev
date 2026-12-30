package com.hotclick.controller;

import com.hotclick.service.ocasion.OcasionService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.concurrent.TimeUnit;

/** Ocasiones públicas (solo lectura, sin JWT). Productos y negocios con las mismas reglas del catálogo público. */
@ConditionalOnProperty(name = "hotclick.ocasiones.enabled", havingValue = "true")
@RestController
@RequestMapping("/api/public/ocasiones")
public class OcasionesPublicController {

    /** Mismos 60 segundos públicos del catálogo; el 404 no se cachea. */
    private static final CacheControl VITRINA = CacheControl.maxAge(60, TimeUnit.SECONDS).cachePublic();

    private final OcasionService servicio;

    public OcasionesPublicController(OcasionService servicio) {
        this.servicio = servicio;
    }

    @GetMapping
    public ResponseEntity<?> listar() {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePublic())
            .body(servicio.listarActivas());
    }

    @GetMapping("/{slug}/productos")
    public ResponseEntity<?> productos(@PathVariable String slug,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "24") int size) {
        return servicio.productos(slug, page, size)
            .<ResponseEntity<?>>map(p -> ResponseEntity.ok().cacheControl(VITRINA).body(p))
            .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{slug}/negocios")
    public ResponseEntity<?> negocios(@PathVariable String slug,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "24") int size) {
        return servicio.negocios(slug, page, size)
            .<ResponseEntity<?>>map(p -> ResponseEntity.ok().cacheControl(VITRINA).body(p))
            .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
