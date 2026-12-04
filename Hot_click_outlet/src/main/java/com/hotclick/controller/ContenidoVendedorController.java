package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.dto.contenido.ContenidoRequest;
import com.hotclick.dto.contenido.ContenidoVista;
import com.hotclick.model.Contenido;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.contenido.ContenidoRechazoException;
import com.hotclick.service.contenido.ContenidoLimites;
import com.hotclick.service.contenido.ContenidoService;
import com.hotclick.service.contenido.VideoContenidoService;
import com.hotclick.service.contenido.VideoNoDisponibleException;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Espacio de contenido del vendedor. El negocio sale SIEMPRE del token ({@link CompanyScope#requireEmpresaId()}),
 * nunca del cuerpo ni de la URL; el contenido de otro negocio responde 404. Apagado ({@code hotclick.contenido.enabled}
 * en false) todo responde 404 antes de llegar acá.
 */
@RestController
@RequestMapping("/api/vendedor/contenido")
public class ContenidoVendedorController {

    private final ContenidoService service;
    private final VideoContenidoService videos;
    private final CompanyScope companyScope;
    private final ContenidoLimites limites;

    public ContenidoVendedorController(ContenidoService service, VideoContenidoService videos, CompanyScope companyScope,
                                      ContenidoLimites limites) {
        this.service = service;
        this.videos = videos;
        this.companyScope = companyScope;
        this.limites = limites;
    }

    @GetMapping
    public ResponseEntity<ResponseDTO> listar(@RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        Page<ContenidoVista> p = service.listar(companyScope.requireEmpresaId(), page, size);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", p.getContent());
        data.put("total", p.getTotalElements());
        data.put("page", p.getNumber());
        data.put("totalPages", p.getTotalPages());
        return ResponseEntity.ok(ResponseDTO.success("Contenido", data));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ResponseDTO> obtener(@PathVariable Long id) {
        return ResponseEntity.ok(ResponseDTO.success("Contenido", service.obtener(companyScope.requireEmpresaId(), id)));
    }

    @PostMapping
    public ResponseEntity<ResponseDTO> crear(@Valid @RequestBody ContenidoRequest request) {
        ContenidoVista c = service.crear(companyScope.requireEmpresaId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ResponseDTO.success("Borrador guardado", c));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ResponseDTO> actualizar(@PathVariable Long id, @Valid @RequestBody ContenidoRequest request) {
        return ResponseEntity.ok(ResponseDTO.success("Borrador guardado",
            service.actualizar(companyScope.requireEmpresaId(), id, request)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ResponseDTO> eliminar(@PathVariable Long id) {
        service.eliminar(companyScope.requireEmpresaId(), id);
        return ResponseEntity.ok(ResponseDTO.success("Contenido eliminado", null));
    }

    /** Pide publicar: PUBLICADO si todo pasó el filtro; EN_REVISION ("En revisión, te avisamos") si algo quedó en duda. */
    @PostMapping("/{id}/publicar")
    public ResponseEntity<ResponseDTO> publicar(@PathVariable Long id) {
        ContenidoVista c = service.publicar(companyScope.requireEmpresaId(), id);
        String mensaje = Contenido.EN_REVISION.equals(c.estado()) ? ContenidoService.MENSAJE_EN_REVISION : "Contenido publicado";
        return ResponseEntity.ok(ResponseDTO.success(mensaje, c));
    }

    /** Foto del contenido (campo {@code file}). Reglas v3: sin textos encima; solo lugar de trabajo o producto solo. */
    @PostMapping("/imagen")
    public ResponseEntity<ResponseDTO> imagen(@RequestParam("file") MultipartFile file) throws IOException {
        Long empresaId = companyScope.requireEmpresaId();
        limites.exigirImagen(empresaId);
        ContenidoService.ImagenSubida r = service.subirImagen(file, empresaId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("url", r.url());
        data.put("enRevision", r.enRevision());
        data.put("estado", r.enRevision() ? "EN_REVISION" : "APROBADA");
        return ResponseEntity.ok(ResponseDTO.success(r.enRevision() ? ContenidoService.MENSAJE_EN_REVISION : "Foto subida", data));
    }

    /** Video como archivo (campo {@code file}): mp4, mov o webm, hasta 60 s, 50 MB y 1080p. */
    @PostMapping("/video")
    public ResponseEntity<ResponseDTO> video(@RequestParam("file") MultipartFile file) throws IOException {
        Long empresaId = companyScope.requireEmpresaId();
        limites.exigirVideo(empresaId);
        boolean moda = service.esNegocioDeModa(empresaId);
        VideoContenidoService.VideoSubido r = videos.subir(file, empresaId, moda);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("videoClave", r.videoClave());
        data.put("videoUrl", r.videoUrl());
        data.put("posterUrl", r.posterUrl());
        data.put("enRevision", r.enRevision());
        data.put("duracionSegundos", r.duracionSegundos());
        return ResponseEntity.ok(ResponseDTO.success(r.enRevision() ? ContenidoService.MENSAJE_EN_REVISION : "Video subido", data));
    }

    /** Una foto o un video incumple las reglas: 400 con el mensaje para el vendedor y {@code data.codigo} con la regla. */
    @ExceptionHandler(ContenidoRechazoException.class)
    public ResponseEntity<ResponseDTO> rechazo(ContenidoRechazoException e) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("codigo", e.getCodigo());
        data.put("rechazado", true);
        return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage(), data));
    }

    /** Demasiadas subidas seguidas del mismo negocio: 429 con Retry-After. */
    @ExceptionHandler(ContenidoLimites.FrecuenciaExcedidaException.class)
    public ResponseEntity<ResponseDTO> demasiadas(ContenidoLimites.FrecuenciaExcedidaException e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
            .header("Retry-After", String.valueOf(e.getReintentarSegundos()))
            .body(ResponseDTO.error(e.getMessage(), Map.of("codigo", "DEMASIADAS_SUBIDAS")));
    }

    /** ffmpeg no está en este entorno: solo la subida de archivos de video; el resto del contenido sigue funcionando. */
    @ExceptionHandler(VideoNoDisponibleException.class)
    public ResponseEntity<ResponseDTO> videoNoDisponible(VideoNoDisponibleException e) {
        Map<String, Object> data = Map.of("codigo", "VIDEO_NO_DISPONIBLE");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(ResponseDTO.error(e.getMessage(), data));
    }
}
