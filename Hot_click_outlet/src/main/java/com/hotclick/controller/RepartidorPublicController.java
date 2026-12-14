package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.service.pedido.RutaEntregaService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Ruta del repartidor por enlace (sin sesión: el token ES la credencial). Rate limit por IP en
 * {@code RateLimitingFilter}. Token inválido, vencido o revocado, o pedido ajeno a la ruta: el mismo 404.
 *
 * <ul>
 *   <li>GET /api/repartidor/{token} → {repartidor, fecha, paradas[...]}</li>
 *   <li>POST /api/repartidor/{token}/pedidos/{pedidoId}/entregado {efectivoRecibido?}</li>
 *   <li>POST /api/repartidor/{token}/pedidos/{pedidoId}/no-entregado {motivo}</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/repartidor")
public class RepartidorPublicController {

    static final String MSG_NO_DISPONIBLE = "Este enlace de ruta no está disponible.";

    public record EntregadoRequest(Integer efectivoRecibido) {}

    public record NoEntregadoRequest(String motivo) {}

    private final RutaEntregaService rutaEntregaService;

    public RepartidorPublicController(RutaEntregaService rutaEntregaService) {
        this.rutaEntregaService = rutaEntregaService;
    }

    @GetMapping("/{token}")
    public ResponseEntity<ResponseDTO> ver(@PathVariable String token) {
        return rutaEntregaService.verPorToken(token)
            .map(r -> sinCache(HttpStatus.OK).body(ResponseDTO.success("Ruta de reparto", r)))
            .orElseGet(RepartidorPublicController::noDisponible);
    }

    @PostMapping("/{token}/pedidos/{pedidoId}/entregado")
    public ResponseEntity<ResponseDTO> entregado(@PathVariable String token, @PathVariable Long pedidoId,
                                                 @RequestBody(required = false) EntregadoRequest body) {
        Integer efectivo = body == null ? null : body.efectivoRecibido();
        return rutaEntregaService.marcarEntregado(token, pedidoId, efectivo)
            ? sinCache(HttpStatus.OK).body(ResponseDTO.success("Entrega registrada", null))
            : noDisponible();
    }

    @PostMapping("/{token}/pedidos/{pedidoId}/no-entregado")
    public ResponseEntity<ResponseDTO> noEntregado(@PathVariable String token, @PathVariable Long pedidoId,
                                                   @RequestBody(required = false) NoEntregadoRequest body) {
        String motivo = body == null ? null : body.motivo();
        return rutaEntregaService.marcarNoEntregado(token, pedidoId, motivo)
            ? sinCache(HttpStatus.OK).body(ResponseDTO.success("Registrado", null))
            : noDisponible();
    }

    private static ResponseEntity.BodyBuilder sinCache(HttpStatus status) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
            .header("X-Robots-Tag", "noindex, nofollow");
    }

    private static ResponseEntity<ResponseDTO> noDisponible() {
        return sinCache(HttpStatus.NOT_FOUND).body(ResponseDTO.error(MSG_NO_DISPONIBLE));
    }
}
