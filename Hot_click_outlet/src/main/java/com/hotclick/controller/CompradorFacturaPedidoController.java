package com.hotclick.controller;

import com.hotclick.controller.pedido.PedidoAccessGuard;
import com.hotclick.dto.ResponseDTO;
import com.hotclick.model.ObligacionFacturaPedido;
import com.hotclick.security.CompanyScope;
import com.hotclick.security.RateLimiter;
import com.hotclick.service.fiscal.obligacion.ObligacionFacturaService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * El comprador pide la factura electrónica de su pedido entregado (hasta 2 días después de la entrega). El comprador
 * sale del JWT y solo puede tocar sus pedidos: uno ajeno o inexistente responde 404. Una sesión de negocio no entra.
 */
@RestController
@RequestMapping("/api/comprador/pedidos/{pedidoId}/factura")
public class CompradorFacturaPedidoController {

    public record SolicitudFactura(String cedula, String nombre, String correo) {}

    private final PedidoAccessGuard guard;
    private final CompanyScope companyScope;
    private final ObligacionFacturaService servicio;
    private final RateLimiter rateLimiter;

    public CompradorFacturaPedidoController(PedidoAccessGuard guard, CompanyScope companyScope,
                                            ObligacionFacturaService servicio, RateLimiter rateLimiter) {
        this.guard = guard;
        this.companyScope = companyScope;
        this.servicio = servicio;
        this.rateLimiter = rateLimiter;
    }

    @GetMapping
    public ResponseEntity<ResponseDTO> estado(@PathVariable Long pedidoId, HttpServletRequest request) {
        Long userId = compradorOnull(request);
        if (userId == null) return ResponseEntity.status(403).body(ResponseDTO.error("Acceso denegado"));
        var e = servicio.elegibilidad(pedidoId, userId);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("disponible", e.disponible());
        m.put("puedePedir", e.puedePedir());
        m.put("motivo", e.motivo());
        m.put("hasta", e.hasta());
        m.put("estado", e.estado());
        return ResponseEntity.ok(ResponseDTO.success("Factura del pedido", m));
    }

    @PostMapping
    public ResponseEntity<ResponseDTO> pedir(@PathVariable Long pedidoId, @RequestBody SolicitudFactura body, HttpServletRequest request) {
        Long userId = compradorOnull(request);
        if (userId == null) return ResponseEntity.status(403).body(ResponseDTO.error("Acceso denegado"));
        if (!rateLimiter.tryAcquireEstricto("usuario:" + userId + ":factura-pedido", 10, 3600)) {
            return ResponseEntity.status(429).body(ResponseDTO.error("Demasiados intentos. Probá más tarde."));
        }
        try {
            ObligacionFacturaPedido o = servicio.solicitar(pedidoId, userId, body.cedula(), body.nombre(), body.correo());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("estado", o.getEstado());
            m.put("solicitadaEn", o.getSolicitadaEn());
            return ResponseEntity.ok(ResponseDTO.success("Factura solicitada", m));
        } catch (ObligacionFacturaService.ConflictoObligacionException e) {
            return ResponseEntity.status(409).body(ResponseDTO.error(e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ResponseDTO.error(e.getMessage()));
        }
    }

    /** Id del comprador, o null si la sesión es de un negocio, soporte o plataforma (no es un comprador). */
    private Long compradorOnull(HttpServletRequest request) {
        if (companyScope.getCurrentEmpresaId() != null || companyScope.isImpersonating()) return null;
        return guard.extractUserId(request);
    }
}
