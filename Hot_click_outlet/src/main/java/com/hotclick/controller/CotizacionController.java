package com.hotclick.controller;

import com.hotclick.dto.CotizacionB2BRequestDTO;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.exception.EmpresaRequeridaException;
import com.hotclick.model.Cotizacion;
import com.hotclick.security.TenantContext;
import com.hotclick.service.CotizacionService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/cotizaciones")
public class CotizacionController {

    @Autowired private CotizacionService cotizacionService;

    // ── Endpoints protegidos (admin empresa) ─────────────────────────────────────

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResponseDTO> listar(
            @RequestParam(required = false) String estado) {
        Long empresaId = empresaDelContexto();
        return ResponseEntity.ok(ResponseDTO.success("ok",
            cotizacionService.listar(empresaId, estado)));
    }

    @GetMapping("/kpis")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResponseDTO> kpis() {
        return ResponseEntity.ok(ResponseDTO.success("ok",
            cotizacionService.kpis(empresaDelContexto())));
    }

    @GetMapping("/{id:\\d+}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResponseDTO> detalle(@PathVariable Long id) {
        return ResponseEntity.ok(ResponseDTO.success("ok",
            cotizacionService.buscarPorId(id, empresaDelContexto())));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResponseDTO> crear(@Valid @RequestBody CotizacionB2BRequestDTO dto) {
        Cotizacion c = cotizacionService.crear(dto, empresaDelContexto());
        return ResponseEntity.ok(ResponseDTO.success("Cotización creada", c));
    }

    @PutMapping("/{id:\\d+}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResponseDTO> actualizar(
            @PathVariable Long id,
            @Valid @RequestBody CotizacionB2BRequestDTO dto) {
        return ResponseEntity.ok(ResponseDTO.success("Actualizada",
            cotizacionService.actualizar(id, dto, empresaDelContexto())));
    }

    @PutMapping("/{id:\\d+}/estado")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResponseDTO> cambiarEstado(
            @PathVariable Long id,
            @RequestParam String estado) {
        return ResponseEntity.ok(ResponseDTO.success("Estado actualizado",
            cotizacionService.cambiarEstado(id, estado, empresaDelContexto())));
    }

    @PostMapping("/{id:\\d+}/duplicar")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResponseDTO> duplicar(@PathVariable Long id) {
        return ResponseEntity.ok(ResponseDTO.success("Cotización duplicada",
            cotizacionService.duplicar(id, empresaDelContexto())));
    }

    @DeleteMapping("/{id:\\d+}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ResponseDTO> eliminar(@PathVariable Long id) {
        cotizacionService.eliminar(id, empresaDelContexto());
        return ResponseEntity.ok(ResponseDTO.success("Eliminada", null));
    }

    /** Negocio de la sesión; el ADMIN de plataforma sin «ver como el negocio» no tiene: 403 EMPRESA_REQUERIDA, no 500. */
    private static Long empresaDelContexto() {
        Long empresaId = TenantContext.get();
        if (empresaId == null) throw new EmpresaRequeridaException();
        return empresaId;
    }

    // ── Enlace público (sin auth) ─────────────────────────────────────────────────

    @GetMapping("/publica/{token}")
    public ResponseEntity<ResponseDTO> publica(@PathVariable UUID token) {
        return ResponseEntity.ok(ResponseDTO.success("ok",
            cotizacionService.buscarPorToken(token)));
    }
}
