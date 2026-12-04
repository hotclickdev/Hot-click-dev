package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.dto.contenido.ContenidoAdminVista;
import com.hotclick.model.Contenido;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.contenido.ContenidoService;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Cola de revisión del contenido de las tiendas (pestaña junto a la de imágenes). Solo el rol ADMIN, como
 * {@link AdminImagenModeracionController}. Apagado ({@code hotclick.contenido.enabled}) responde 404.
 */
@RestController
@RequestMapping("/api/admin/contenido")
@PreAuthorize("hasRole('ADMIN')")
public class ContenidoAdminController {

    private final ContenidoService service;
    private final AuditoriaAdminRegistroService auditoria;
    private final com.hotclick.security.CompanyScope companyScope;

    public ContenidoAdminController(ContenidoService service, AuditoriaAdminRegistroService auditoria,
                                    com.hotclick.security.CompanyScope companyScope) {
        this.service = service;
        this.auditoria = auditoria;
        this.companyScope = companyScope;
    }

    /** {@code estado}: EN_REVISION (por defecto), PUBLICADO, RECHAZADO o BORRADOR. */
    @GetMapping
    public ResponseEntity<ResponseDTO> cola(@RequestParam(required = false) String estado,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "50") int size) {
        String e = estado == null || estado.isBlank() ? Contenido.EN_REVISION : estado.trim().toUpperCase(Locale.ROOT);
        Page<ContenidoAdminVista> p = service.cola(List.of(e), page, size);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("conteos", service.conteos());
        data.put("total", p.getTotalElements());
        data.put("items", p.getContent());
        return ResponseEntity.ok(ResponseDTO.success("Contenido en revisión", data));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ResponseDTO> detalle(@PathVariable Long id) {
        return ResponseEntity.ok(ResponseDTO.success("Contenido", service.detalleAdmin(id)));
    }

    @PutMapping("/{id}/aprobar")
    public ResponseEntity<ResponseDTO> aprobar(@PathVariable Long id) throws IOException {
        var c = service.aprobar(id, companyScope.getCurrentUserId());
        auditoria.registrarSiAdmin("CONTENIDO_APROBADO", "CONTENIDO", id, c.empresaId(), "Contenido aprobado en la cola de revisión");
        return ResponseEntity.ok(ResponseDTO.success("Contenido aprobado", c));
    }

    /** Cuerpo: {@code {"motivo": "..."}}. El motivo se le muestra al vendedor. */
    @PutMapping("/{id}/rechazar")
    public ResponseEntity<ResponseDTO> rechazar(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        var c = service.rechazar(id, body == null ? null : body.get("motivo"));
        auditoria.registrarSiAdmin("CONTENIDO_RECHAZADO", "CONTENIDO", id, c.empresaId(), "Contenido rechazado en la cola de revisión");
        return ResponseEntity.ok(ResponseDTO.success("Contenido rechazado", c));
    }
}
