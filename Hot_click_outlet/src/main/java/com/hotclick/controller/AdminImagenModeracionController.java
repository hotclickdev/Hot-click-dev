package com.hotclick.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.ImagenModerada;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.AuditoriaAdminRegistroService;
import com.hotclick.service.ImageModerationService;
import org.springframework.data.domain.Page;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pestaña "Imágenes" del panel de plataforma: cola del filtro de imágenes.
 * Decisión del dueño (D3): revisa solo el rol ADMIN.
 */
@RestController
@RequestMapping("/api/admin/imagenes")
@PreAuthorize("hasRole('ADMIN')")
public class AdminImagenModeracionController {

    private static final List<String> COLA = List.of(ImagenModerada.PENDIENTE_REVISION, ImagenModerada.RECHAZADA);

    private final ImageModerationService moderacion;
    private final CompanyScope companyScope;
    private final AuditoriaAdminRegistroService auditoria;
    private final com.hotclick.service.moderacion.RemoderacionImagenes remoderacion;
    private final ObjectMapper mapper = new ObjectMapper();

    public AdminImagenModeracionController(ImageModerationService moderacion, CompanyScope companyScope,
                                           AuditoriaAdminRegistroService auditoria,
                                           com.hotclick.service.moderacion.RemoderacionImagenes remoderacion) {
        this.remoderacion = remoderacion;
        this.moderacion = moderacion;
        this.companyScope = companyScope;
        this.auditoria = auditoria;
    }

    /** {@code estado}: PENDIENTE_REVISION, RECHAZADA, APROBADA, PENDIENTE_ANALISIS o vacío (= pendientes + rechazadas). */
    @GetMapping
    public ResponseEntity<ResponseDTO> listar(@RequestParam(required = false) String estado,
                                              @RequestParam(defaultValue = "0") int pagina,
                                              @RequestParam(defaultValue = "50") int tamano) {
        List<String> estados = estado == null || estado.isBlank() ? COLA : List.of(estado.trim().toUpperCase(java.util.Locale.ROOT));
        Page<ImagenModerada> page = moderacion.listar(estados, pagina, tamano);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("modo", moderacion.modo());
        data.put("conteos", moderacion.conteos());
        data.put("total", page.getTotalElements());
        data.put("items", page.getContent().stream().map(this::aMapa).toList());
        return ResponseEntity.ok(ResponseDTO.success("Imágenes", data));
    }

    /** Bytes de la imagen (también las de cuarentena privada). El panel la muestra difuminada. */
    @GetMapping("/{id}/archivo")
    public ResponseEntity<byte[]> archivo(@PathVariable Long id) {
        byte[] bytes = moderacion.leerArchivo(id);
        String ext = moderacion.extensionDe(id);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .header("Cross-Origin-Resource-Policy", "same-origin")
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "default-src 'none'")
            .contentType(MediaType.parseMediaType(com.hotclick.service.storage.StorageUrlHelper.contentTypeImagen("x." + ext)))
            .body(bytes);
    }

    @PutMapping("/{id}/aprobar")
    public ResponseEntity<ResponseDTO> aprobar(@PathVariable Long id) {
        ImagenModerada f = moderacion.aprobar(id, companyScope.getCurrentUserId());
        auditoria.registrarSiAdmin("IMAGEN_APROBADA", "IMAGEN", id, f.getEmpresaId(), "Imagen aprobada en la cola de revisión");
        return ResponseEntity.ok(ResponseDTO.success("Imagen aprobada", aMapa(f)));
    }

    @PutMapping("/{id}/rechazar")
    public ResponseEntity<ResponseDTO> rechazar(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        String motivo = body == null ? null : body.get("motivo");
        ImagenModerada f = moderacion.rechazar(id, companyScope.getCurrentUserId(), motivo);
        auditoria.registrarSiAdmin("IMAGEN_RECHAZADA", "IMAGEN", id, f.getEmpresaId(), "Imagen rechazada en la cola de revisión");
        return ResponseEntity.ok(ResponseDTO.success("Imagen rechazada", aMapa(f)));
    }

    /** Re-moderación manual de las fotos de producto ya publicadas (solo registra). Ver scripts/remoderar-imagenes.sh. */
    @PostMapping("/remoderar")
    public ResponseEntity<ResponseDTO> remoderar(@RequestParam(defaultValue = "25") int limite) {
        return ResponseEntity.ok(ResponseDTO.success("Lote procesado", remoderacion.lote(limite)));
    }

    private Map<String, Object> aMapa(ImagenModerada f) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", f.getId());
        m.put("origen", f.getOrigen());
        m.put("estado", f.getEstado());
        m.put("motivo", f.getMotivo());
        m.put("modo", f.getModo());
        m.put("empresaId", f.getEmpresaId());
        m.put("enCuarentena", f.getClaveCuarentena() != null);
        m.put("urlPublica", f.getUrlPublica());
        m.put("puntajes", leerPuntajes(f.getPuntajes()));
        m.put("creadoEn", f.getCreadoEn());
        m.put("revisadoEn", f.getRevisadoEn());
        return m;
    }

    private Object leerPuntajes(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return mapper.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }
}
