package com.hotclick.controller;

import com.hotclick.dto.ResponseDTO;
import com.hotclick.security.CompanyScope;
import com.hotclick.service.billing.AdminBillingService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Consola de billing de plataforma (super-admin).
 * Distinta de {@code /api/billing/**} (self-serve del tenant).
 */
@RestController
@RequestMapping("/api/admin/billing")
@PreAuthorize("hasRole('ADMIN')")
public class AdminBillingController {

    private final AdminBillingService billingService;
    private final CompanyScope companyScope;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.hotclick.service.suscripcion.TrialPlanesPagoService trialPlanesPago;

    public AdminBillingController(AdminBillingService billingService, CompanyScope companyScope) {
        this.billingService = billingService;
        this.companyScope = companyScope;
    }

    @GetMapping("/empresas")
    public ResponseDTO listar(@RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "50") int size) {
        return ResponseDTO.success("Billing de plataforma", billingService.listarConsola(page, size));
    }

    /**
     * Soporte: libera la marca del primer mes gratis de un negocio (p. ej. abandonó antes de guardar la tarjeta).
     * Solo ADMIN; motivo obligatorio; queda en la auditoría. No concede nada por sí sola: la elegibilidad exige además
     * no tener historial de pago ni estar en impago.
     */
    @org.springframework.web.bind.annotation.PostMapping("/empresas/{id}/primer-mes-gratis/liberar")
    public ResponseDTO liberarPrimerMesGratis(@PathVariable Long id,
            @jakarta.validation.Valid @org.springframework.web.bind.annotation.RequestBody
            com.hotclick.dto.LiberarPrimerMesGratisRequest body) {
        companyScope.assertCanAccess(id);
        if (trialPlanesPago == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "Primer mes gratis no disponible");
        }
        boolean habia = trialPlanesPago.liberarMarca(id, body.motivo());
        return ResponseDTO.success(habia ? "Marca liberada" : "El negocio no tenía marca", java.util.Map.of("liberada", habia));
    }

    @GetMapping("/empresas/{id}")
    public ResponseDTO detalle(@PathVariable Long id) {
        companyScope.assertCanAccess(id);
        return ResponseDTO.success("Billing empresa", billingService.detalleEmpresa(id));
    }
}
