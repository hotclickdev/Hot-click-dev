package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.service.encargofoto.EncargoFotoService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Bandeja de encargos desde la foto. Solo ADMIN de plataforma: los negocios y su equipo no la ven. */
@RestController
@RequestMapping("/api/admin/encargos-foto")
@PreAuthorize("hasRole('ADMIN')")
public class AdminEncargoFotoController {

    public record Cambio(String estado, String notaInterna) {}

    public record Respuesta(String mensaje) {}

    private final EncargoFotoService encargos;

    public AdminEncargoFotoController(EncargoFotoService encargos) {
        this.encargos = encargos;
    }

    @GetMapping
    public ResponseEntity<ResponseDTO> listar(@RequestParam(required = false) String filtro,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ResponseDTO.success("Encargos", encargos.listar(filtro, page, size)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ResponseDTO> actualizar(@PathVariable Long id, @RequestBody Cambio cambio) {
        return ResponseEntity.ok(ResponseDTO.success("Encargo actualizado",
            encargos.actualizar(id, cambio.estado(), cambio.notaInterna())));
    }

    @PostMapping("/{id}/responder")
    public ResponseEntity<ResponseDTO> responder(@PathVariable Long id, @RequestBody Respuesta respuesta) {
        return ResponseEntity.ok(ResponseDTO.success("Respuesta guardada", encargos.responder(id, respuesta.mensaje())));
    }

    @PostMapping("/{id}/avisar-negocios")
    public ResponseEntity<ResponseDTO> avisarNegocios(@PathVariable Long id) {
        return ResponseEntity.ok(ResponseDTO.success("Avisos procesados", encargos.avisarNegocios(id)));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ResponseDTO> estado(ResponseStatusException ex) {
        return EncargoFotoPublicController.respuestaDe(ex);
    }
}
