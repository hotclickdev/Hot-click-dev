package com.hotclick.controller.pedido;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.service.pedido.PedidoEntregaNegocioService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * R-002: «Marcar como entregado» del panel del negocio (retiro en tienda o entrega propia). Las reglas viven en
 * {@link PedidoEntregaNegocioService}; 403 (rol u otra empresa) y 409 (método de envío o estado) los mapea el
 * GlobalExceptionHandler.
 */
@RestController
@RequestMapping("/api/pedidos")
public class PedidoEntregaNegocioController {

    private final PedidoEntregaNegocioService servicio;

    public PedidoEntregaNegocioController(PedidoEntregaNegocioService servicio) {
        this.servicio = servicio;
    }

    @PostMapping("/{id}/marcar-entregado")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ResponseDTO> marcarEntregado(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(ResponseDTO.success("Pedido marcado como entregado", servicio.marcarEntregado(id)));
        } catch (RecursoNoEncontradoException e) {
            return ResponseEntity.status(404).body(ResponseDTO.error("Pedido no encontrado"));
        }
    }
}
