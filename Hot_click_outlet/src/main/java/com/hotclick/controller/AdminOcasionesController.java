package com.hotclick.controller;

import com.hotclick.dto.OcasionAdminRequest;
import com.hotclick.dto.OcasionesProductoRequest;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.ocasion.OcasionService;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Edición de ocasiones: SOLO administrador de plataforma (regla de ruta y {@code @PreAuthorize}). Los negocios
 * no pueden cambiar las ocasiones de sus productos; las etiquetas que pone la IA las corrige el administrador.
 */
@ConditionalOnProperty(name = "hotclick.ocasiones.enabled", havingValue = "true")
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminOcasionesController {

    private final OcasionService servicio;
    private final AuditoriaAdminRegistroService auditoria;

    public AdminOcasionesController(OcasionService servicio, AuditoriaAdminRegistroService auditoria) {
        this.servicio = servicio;
        this.auditoria = auditoria;
    }

    @GetMapping("/ocasiones")
    public ResponseEntity<?> listar() {
        return ResponseEntity.ok(servicio.listarTodas());
    }

    @PostMapping("/ocasiones")
    public ResponseEntity<?> crear(@RequestBody @Valid OcasionAdminRequest body) {
        try {
            var o = servicio.crear(body);
            auditoria.registrarAccionAdmin("OCASION_CREAR", "OCASION", o.id(), null, "Ocasión " + o.slug());
            return ResponseEntity.ok(o);
        } catch (OcasionService.OcasionDuplicadaException e) {
            return ResponseEntity.status(409).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }

    @PutMapping("/ocasiones/{id}")
    public ResponseEntity<?> actualizar(@PathVariable Long id, @RequestBody @Valid OcasionAdminRequest body) {
        try {
            var c = servicio.actualizar(id, body);
            auditoria.registrarAccionAdmin("OCASION_EDITAR", "OCASION", id, null,
                "Ocasión " + c.despues().slug() + ": activa " + c.antes().activo() + " -> " + c.despues().activo()
                    + ", orden " + c.antes().orden() + " -> " + c.despues().orden());
            return ResponseEntity.ok(c.despues());
        } catch (RecursoNoEncontradoException e) {
            return ResponseEntity.status(404).body(Map.of("error", "Ocasión no encontrada"));
        }
    }

    @GetMapping("/productos/{id}/ocasiones")
    public ResponseEntity<?> deProducto(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(Map.of("slugs", servicio.ocasionesDeProducto(id)));
        } catch (RecursoNoEncontradoException e) {
            return ResponseEntity.status(404).body(Map.of("error", "Producto no encontrado"));
        }
    }

    @PutMapping("/productos/{id}/ocasiones")
    public ResponseEntity<?> fijar(@PathVariable Long id, @RequestBody @Valid OcasionesProductoRequest body) {
        try {
            var c = servicio.fijarComoAdmin(id, body.slugs());
            auditoria.registrarAccionAdmin("PRODUCTO_OCASIONES", "PRODUCTO", id, c.empresaId(),
                "Ocasiones: [" + String.join(",", c.antes()) + "] -> [" + String.join(",", c.despues()) + "]");
            return ResponseEntity.ok(Map.of("slugs", c.despues()));
        } catch (RecursoNoEncontradoException e) {
            return ResponseEntity.status(404).body(Map.of("error", "Producto no encontrado"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", com.hotclick.utils.ErrorPublico.mensaje(e)));
        }
    }
}
