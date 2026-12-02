package com.hotclick.controller.observabilidad;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.incident.IncidentPropuestaStore;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Borradores del bot de incidentes (hallazgo 1, auditoría 2026-12-01). Solo ADMIN de plataforma y sin
 * impersonar. Es de solo lectura: el admin revisa y, si sirve, crea la rama y el PR a mano.
 *
 * GET /api/admin/observabilidad/incidentes/propuestas
 */
@RestController
@RequestMapping("/api/admin/observabilidad/incidentes")
@PreAuthorize("hasRole('ADMIN')")
public class IncidentePropuestaController {

    private final IncidentPropuestaStore store;
    private final CompanyScope companyScope;

    public IncidentePropuestaController(IncidentPropuestaStore store, CompanyScope companyScope) {
        this.store = store;
        this.companyScope = companyScope;
    }

    @GetMapping("/propuestas")
    public ResponseEntity<ResponseDTO> propuestas() {
        if (companyScope.isImpersonating()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ResponseDTO.error("No disponible en sesión de soporte"));
        }
        return ResponseEntity.ok(ResponseDTO.success("Propuestas de incidentes (no confiables, revisar a mano)",
            store.listar()));
    }
}
