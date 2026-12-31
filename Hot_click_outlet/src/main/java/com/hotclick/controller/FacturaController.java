package com.hotclick.controller;

import com.hotclick.dto.ComprobanteEmitido;
import com.hotclick.dto.ComprobantePorRevisar;
import com.hotclick.model.ComprobanteFiscal;
import com.hotclick.service.FacturacionService;
import com.hotclick.service.facturacion.FacturaConsultaService;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/facturas")
public class FacturaController {

    private final FacturacionService facturacionService;
    private final FacturaConsultaService consultaService;
    private final com.hotclick.security.PropietarioGuard propietarioGuard;
    private final com.hotclick.security.CompanyScope companyScope;

    public FacturaController(FacturacionService facturacionService,
                              FacturaConsultaService consultaService,
                              com.hotclick.security.PropietarioGuard propietarioGuard,
                              com.hotclick.security.CompanyScope companyScope) {
        this.facturacionService = facturacionService;
        this.consultaService = consultaService;
        this.propietarioGuard = propietarioGuard;
        this.companyScope = companyScope;
    }

    /** QA2-área2: los comprobantes fiscales solo los lee el PROPIETARIO o el ADMIN (403, nunca 500). */
    private void exigirLectura() {
        if (companyScope.isAdminIT()) return;
        propietarioGuard.exigirGestionEmpresa(companyScope.getCurrentEmpresaIdOrOwn());
    }

    /**
     * Inicia la emisión de un comprobante para un pedido.
     * Retorna inmediatamente con estado PENDIENTE; el envío es asíncrono.
     *
     * Body opcional: { "tipo": "01" | "04" }
     * Default: "04" (Tiquete Electrónico — no requiere datos del receptor)
     *
     * Área 7 N1: solo el admin de HotClick emite, y siempre a nombre de HotClick
     * (docs/traspaso/plan-scrum.md:21). Cualquier otro rol recibe 403 sin reservar consecutivo.
     *
     * Responde con {@link ComprobanteEmitido} y no con la entidad: serializar {@code ComprobanteFiscal}
     * tocaba {@code empresa} y {@code pedido} LAZY con la sesión ya cerrada (500 con el comprobante ya
     * emitido) y, de cargarse, expondría la empresa con sus datos de Hacienda.
     */
    @PostMapping("/emitir/{pedidoId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ComprobanteEmitido> emitir(
            @PathVariable Long pedidoId,
            @RequestBody(required = false) Map<String, String> body) {

        if (!companyScope.isAdminIT()) {
            throw new org.springframework.security.access.AccessDeniedException(
                "Solo el admin de HotClick puede emitir comprobantes.");
        }
        String tipo = (body != null) ? body.get("tipo") : null;
        ComprobanteFiscal cf = facturacionService.emitir(pedidoId, tipo);
        return ResponseEntity.accepted().body(ComprobanteEmitido.de(cf));
    }

    /**
     * Lista comprobantes de la empresa autenticada con paginación.
     * Filtros opcionales por estado y rango de fecha de emisión (fechaDesde/fechaHasta
     * son solo fecha; fechaHasta se extiende a fin de día para incluir todo el día).
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<Page<ComprobanteEmitido>> listar(
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String estado,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaDesde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaHasta) {
        exigirLectura();
        return ResponseEntity.ok(consultaService.listar(page, size, estado, fechaDesde, fechaHasta));
    }

    /** Lista de revisión del admin de HotClick: comprobantes de ventas canceladas, anuladas o devueltas. */
    @GetMapping("/por-revisar")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Page<ComprobantePorRevisar>> porRevisar(
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {
        if (!companyScope.isAdminIT()) {
            throw new org.springframework.security.access.AccessDeniedException(
                "Solo el admin de HotClick puede ver esta lista.");
        }
        return ResponseEntity.ok(consultaService.porRevisar(page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ComprobanteEmitido> detalle(@PathVariable Long id) {
        exigirLectura();
        return ResponseEntity.ok(consultaService.detalle(id));
    }

    @GetMapping("/{id}/estado")
    @PreAuthorize("hasAnyRole('ADMIN','EMPRENDEDOR')")
    public ResponseEntity<ComprobanteEmitido> estado(@PathVariable Long id) {
        exigirLectura();
        return ResponseEntity.ok(consultaService.detalle(id));
    }
}
