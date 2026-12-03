package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.fondo.CupoFondoBlancoService;
import com.hotclick.service.fondo.FondoBlancoService;
import com.hotclick.service.fondo.FondoBlancoService.Codigo;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Botón "Fondo blanco" de la foto de producto (ver {@link FondoBlancoService}).
 *
 * <ul>
 *   <li>{@code GET  /api/productos/fondo-blanco/cupo}: si el botón está activo y cuántas fotos quedan este mes.</li>
 *   <li>{@code POST /api/productos/fondo-blanco} {@code {"url": "..."}}: encola una foto ya subida (202).</li>
 *   <li>{@code GET  /api/productos/fondo-blanco/{id}}: estado; en LISTO trae la vista previa en JPG (base64).</li>
 * </ul>
 * Nada se guarda aquí: "Usar" sube la vista previa como imagen nueva por {@code POST /api/productos/imagen}.
 */
@RestController
@RequestMapping("/api/productos/fondo-blanco")
@PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
public class FondoBlancoController {

    private final FondoBlancoService service;
    private final CupoFondoBlancoService cupos;
    private final CompanyScope companyScope;

    public FondoBlancoController(FondoBlancoService service, CupoFondoBlancoService cupos, CompanyScope companyScope) {
        this.service = service;
        this.cupos = cupos;
        this.companyScope = companyScope;
    }

    @GetMapping("/cupo")
    public ResponseEntity<ResponseDTO> cupo() {
        Long empresaId = companyScope.requireEmpresaIdOrAdmin();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("activo", service.activo());
        if (service.activo() && empresaId != null) {
            CupoFondoBlancoService.Cupo c = cupos.consultar(empresaId);
            data.put("usados", c.usados());
            data.put("limite", c.limite());
            data.put("restantes", c.restantes());
        }
        return ResponseEntity.ok(ResponseDTO.success("ok", data));
    }

    @PostMapping
    public ResponseEntity<ResponseDTO> encolar(@RequestBody(required = false) Map<String, Object> body) {
        Long empresaId = companyScope.requireEmpresaIdOrAdmin();
        Long usuarioId = companyScope.getCurrentUserId();
        Object url = body == null ? null : body.get("url");
        try {
            FondoBlancoService.Estado e = service.encolar(url instanceof String s ? s : null, empresaId, usuarioId);
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ResponseDTO.success("En cola", vista(e)));
        } catch (FondoBlancoService.RechazoException r) {
            return rechazo(r.codigo());
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<ResponseDTO> estado(@PathVariable String id) {
        Long empresaId = companyScope.requireEmpresaIdOrAdmin();
        Long usuarioId = companyScope.getCurrentUserId();
        return service.estado(id, empresaId, usuarioId)
            .map(e -> ResponseEntity.ok(ResponseDTO.success("ok", vista(e))))
            .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ResponseDTO.error("No encontrado")));
    }

    static Map<String, Object> vista(FondoBlancoService.Estado e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.id());
        m.put("estado", e.estado());
        if (e.codigo() != null) m.put("codigo", e.codigo().name());
        if (e.imagenJpg() != null) {
            m.put("imagen", "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(e.imagenJpg()));
        }
        return m;
    }

    static ResponseEntity<ResponseDTO> rechazo(Codigo codigo) {
        HttpStatus status = switch (codigo) {
            case URL_INVALIDA, IMAGEN_INVALIDA -> HttpStatus.BAD_REQUEST;
            case EN_REVISION -> HttpStatus.CONFLICT;
            case SIN_CUPO, COLA_LLENA -> HttpStatus.TOO_MANY_REQUESTS;
            case APAGADO, NO_DISPONIBLE, LENTO -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        return ResponseEntity.status(status).body(ResponseDTO.error(mensaje(codigo), Map.of("codigo", codigo.name())));
    }

    static String mensaje(Codigo codigo) {
        return switch (codigo) {
            case APAGADO, NO_DISPONIBLE, LENTO -> "El fondo blanco no está disponible ahora. Probá más tarde.";
            case URL_INVALIDA -> "Esa foto no se puede procesar. Subila de nuevo y probá otra vez.";
            case IMAGEN_INVALIDA -> "No se pudo leer la foto. Probá con otra en JPG o PNG.";
            case EN_REVISION -> "La foto todavía está en revisión.";
            case SIN_CUPO -> "Ya usaste las fotos con fondo blanco de este mes.";
            case COLA_LLENA -> "Hay muchas fotos en proceso. Esperá un momento y probá otra vez.";
        };
    }
}
