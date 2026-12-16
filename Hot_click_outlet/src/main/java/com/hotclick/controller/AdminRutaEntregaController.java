package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.service.pedido.AvisoNegocioRutaService;
import com.hotclick.service.pedido.RutaEntregaService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Rutas de reparto (admin de plataforma, sin impersonar; el servicio lo verifica y audita crear y revocar).
 *
 * <ul>
 *   <li>POST /api/admin/rutas {nombreRepartidor, telefonoWhatsapp, pedidoIds} → {id, url, whatsappUrl}</li>
 *   <li>GET /api/admin/rutas → rutas de los últimos 7 días con el estado de cada parada</li>
 *   <li>GET /api/admin/rutas/{id}/avisos-negocio → por negocio, solo sus productos, dirección y forma de pago</li>
 *   <li>POST /api/admin/rutas/{id}/revocar</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/admin/rutas")
@PreAuthorize("hasRole('ADMIN')")
public class AdminRutaEntregaController {

    private final RutaEntregaService rutaEntregaService;
    private final AvisoNegocioRutaService avisoNegocioRutaService;

    public AdminRutaEntregaController(RutaEntregaService rutaEntregaService,
                                      AvisoNegocioRutaService avisoNegocioRutaService) {
        this.rutaEntregaService = rutaEntregaService;
        this.avisoNegocioRutaService = avisoNegocioRutaService;
    }

    @PostMapping
    public ResponseEntity<ResponseDTO> crear(@RequestBody RutaEntregaService.CrearRutaRequest body) {
        // El enlace lleva el token en claro (se muestra una sola vez): que no quede en ninguna caché.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(ResponseDTO.success("Ruta creada", rutaEntregaService.crear(body)));
    }

    @GetMapping
    public ResponseEntity<ResponseDTO> listar() {
        return ResponseEntity.ok(ResponseDTO.success("Rutas de reparto", rutaEntregaService.listar()));
    }

    /** «Avisar al negocio»: un aviso por negocio de la ruta, cada uno solo con sus productos. */
    @GetMapping("/{id}/avisos-negocio")
    public ResponseEntity<ResponseDTO> avisosNegocio(@PathVariable Long id) {
        return avisoNegocioRutaService.avisosDeRuta(id)
            .map(avisos -> ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ResponseDTO.success("Avisos por negocio", avisos)))
            .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).body(ResponseDTO.error("Ruta no encontrada")));
    }

    @PostMapping("/{id}/revocar")
    public ResponseEntity<ResponseDTO> revocar(@PathVariable Long id) {
        if (!rutaEntregaService.revocar(id)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ResponseDTO.error("Ruta no encontrada"));
        }
        return ResponseEntity.ok(ResponseDTO.success("Ruta revocada", null));
    }
}
