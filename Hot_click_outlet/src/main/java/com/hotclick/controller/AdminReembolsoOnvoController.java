package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Pedido;
import com.hotclick.service.PedidoService;
import com.hotclick.service.reembolso.ReembolsoOnvoService;
import com.hotclick.service.reembolso.ReembolsoOnvoService.ReembolsoException;
import com.hotclick.service.reembolso.ReembolsoOnvoService.ResolucionManual;
import com.hotclick.service.reembolso.ReembolsoOnvoService.Resultado;
import com.hotclick.utils.InputSanitizer;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Reembolso de un pedido pagado por ONVO. Solo ADMIN de plataforma.
 * POST /api/admin/pedidos/{pedidoId}/reembolso-onvo → 200 reembolsado, 202 en proceso en ONVO,
 * POST .../reembolso-onvo/resolucion {resultado: DEVUELTO|NO_DEVUELTO, confirmado} → registra la revisión
 * manual en ONVO con usuario y fecha; DEVUELTO solo con confirmado=true.
 * 202 con codigo REEMBOLSO_SINPE_MANUAL: pago SINPE por ONVO, queda pendiente y se devuelve a mano; luego
 * resolucion DEVUELTO. 409 no aplica (p. ej. pagado por fuera de la app: se cancela como siempre), 502 ONVO rechazó o no confirmó.
 */
@PreAuthorize("hasRole('ADMIN')")
@RestController
@RequestMapping("/api/admin")
public class AdminReembolsoOnvoController {

    private final ReembolsoOnvoService reembolsoOnvoService;
    private final PedidoService pedidoService;
    private final InputSanitizer sanitizer;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.hotclick.service.AuditoriaAdminRegistroService auditoria;

    /** Solo ids, estado y resultado del reembolso: nada de datos de tarjeta ni tokens de ONVO. */
    private void auditar(String accion, Long pedidoId, String detalle) {
        if (auditoria != null) auditoria.registrarAccionAdmin(accion, "PEDIDO", pedidoId, null, detalle);
    }

    public AdminReembolsoOnvoController(ReembolsoOnvoService reembolsoOnvoService, PedidoService pedidoService,
                                        InputSanitizer sanitizer) {
        this.reembolsoOnvoService = reembolsoOnvoService;
        this.pedidoService = pedidoService;
        this.sanitizer = sanitizer;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/pedidos/{pedidoId}/reembolso-onvo")
    public ResponseEntity<ResponseDTO> reembolsar(@PathVariable Long pedidoId) {
        return responder(pedidoId, () -> reembolsoOnvoService.reembolsar(pedidoId));
    }

    public record ForzarRequest(String motivo) {}

    /**
     * Reembolso fuera de la política de devoluciones (preparación iniciada o listo para retirar). El motivo es
     * obligatorio y se audita ANTES de tocar ONVO: si no se puede registrar, no se devuelve nada.
     */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/pedidos/{pedidoId}/reembolso-onvo/forzado")
    public ResponseEntity<ResponseDTO> reembolsarForzado(@PathVariable Long pedidoId,
                                                         @RequestBody(required = false) ForzarRequest body) {
        String motivo = body == null ? null : sanitizer.cleanWithLimit(body.motivo(), 300);
        if (motivo == null || motivo.isBlank()) {
            return ResponseEntity.badRequest().body(
                ResponseDTO.error("Escribí el motivo para reembolsar fuera de la política de devoluciones."));
        }
        if (auditoria == null) throw new IllegalStateException("Sin auditoría no se puede forzar un reembolso");
        Pedido pedido;
        try {
            pedido = pedidoService.buscarPorId(pedidoId);
        } catch (RecursoNoEncontradoException e) {
            return ResponseEntity.status(404).body(ResponseDTO.error(e.getMessage()));
        }
        auditoria.registrar(com.hotclick.service.AuditoriaAdminRegistroService.REEMBOLSO_ONVO_FORZADO, "PEDIDO",
            pedidoId, pedido.getEmpresaId(), "Solicitado fuera de la política de devoluciones. Estado previo: "
                + pedido.getEstadoPedido() + ". Motivo: " + motivo);
        return responder(pedidoId, () -> reembolsoOnvoService.reembolsar(pedidoId, "ADMIN", true));
    }

    private ResponseEntity<ResponseDTO> responder(Long pedidoId, java.util.function.Supplier<Resultado> accion) {
        try {
            Resultado r = accion.get();
            Map<String, Object> datos = new java.util.HashMap<>(Map.of(
                "pedidoId", pedidoId, "estadoPedido", r.estadoPedido(), "estadoPago", r.estadoPago()));
            if (r.codigo() != null) datos.put("codigo", r.codigo());
            if (r.status() == 200 || r.status() == 202) {
                auditar(com.hotclick.service.AuditoriaAdminRegistroService.REEMBOLSO_ONVO, pedidoId,
                    "http " + r.status() + ", pedido " + r.estadoPedido() + ", pago " + r.estadoPago()
                        + (r.codigo() != null ? ", " + r.codigo() : ""));
            }
            return ResponseEntity.status(r.status()).body(ResponseDTO.success(r.mensaje(), datos));
        } catch (ReembolsoException e) {
            ResponseDTO cuerpo = e.getCodigo() == null
                ? ResponseDTO.error(e.getMessage())
                : ResponseDTO.error(e.getMessage(), Map.of("codigo", e.getCodigo()));
            return ResponseEntity.status(e.getStatus()).body(cuerpo);
        }
    }

    public record ResolucionRequest(String resultado, Boolean confirmado) {}

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/pedidos/{pedidoId}/reembolso-onvo/resolucion")
    public ResponseEntity<ResponseDTO> resolver(@PathVariable Long pedidoId, @RequestBody(required = false) ResolucionRequest body,
                                                Authentication auth) {
        ResolucionManual resolucion;
        try {
            resolucion = body == null || body.resultado() == null ? null : ResolucionManual.valueOf(body.resultado().trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            resolucion = null;
        }
        try {
            Resultado r = reembolsoOnvoService.resolverManual(pedidoId, resolucion,
                body != null && Boolean.TRUE.equals(body.confirmado()), auth == null ? null : auth.getName());
            auditar(com.hotclick.service.AuditoriaAdminRegistroService.REEMBOLSO_ONVO_RESOLUCION, pedidoId,
                resolucion + (body != null && Boolean.TRUE.equals(body.confirmado()) ? " (confirmado)" : "")
                    + ", pedido " + r.estadoPedido() + ", pago " + r.estadoPago());
            return ResponseEntity.ok(ResponseDTO.success(r.mensaje(), Map.of(
                "pedidoId", pedidoId, "estadoPedido", r.estadoPedido(), "estadoPago", r.estadoPago())));
        } catch (ReembolsoException e) {
            return ResponseEntity.status(e.getStatus()).body(ResponseDTO.error(e.getMessage()));
        }
    }
}
