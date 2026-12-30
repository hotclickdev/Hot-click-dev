package com.hotclick.service.tenant;

import com.hotclick.exception.RecursoNoEncontradoException;
import com.hotclick.model.Empresa;
import com.hotclick.model.Plan;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.FeatureFlagService;
import com.hotclick.service.suscripcion.MembresiaPlan;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

@Component
public class TenantInfoBuilder {

    private final EmpresaRepository empresaRepo;
    private final FeatureFlagService flagService;

    /** A-2: elegibilidad del negocio para el primer mes gratis. Sin bean (tests) el campo sale en false. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.hotclick.service.suscripcion.TrialPlanesPagoService trialPlanesPago;

    public TenantInfoBuilder(EmpresaRepository empresaRepo, FeatureFlagService flagService) {
        this.empresaRepo = empresaRepo;
        this.flagService = flagService;
    }

    @Cacheable(value = "tenantInfo", key = "#empresaId")
    @Transactional(readOnly = true)
    public Map<String, Object> getTenantInfo(Long empresaId) {
        Empresa empresa = empresaRepo.findById(empresaId)
            .orElseThrow(() -> RecursoNoEncontradoException.conDetalle("Empresa no encontrada", "empresaId=" + empresaId));

        Plan plan = empresa.getPlan();
        Map<String, Object> info = new HashMap<>();

        info.put("planNombre",   plan != null ? plan.getNombre() : "Sin plan");
        info.put("planId",       plan != null ? plan.getId()     : null);
        info.put("estadoPlan",   empresa.getEstadoPlan());
        info.put("estadoEmpresa", empresa.getEstadoEmpresa());
        info.put("planSolicitado", empresa.getPlanSolicitado());
        info.put("trialDias",    empresa.getTrialDiasRestantes());
        info.put("fechaVenc",    empresa.getFechaVencPlan());
        info.put("timezone",     empresa.getTimezone());
        // V299: el panel y la caja muestran por qué la tienda está en pausa y cómo reactivarla.
        info.put("suspendidoFactura", empresa.isSuspendidoFactura());
        // A-2: true solo si ESTE negocio recibiría el primer mes gratis en PYME/NEGOCIO_PLUS ahora mismo.
        info.put("primerMesGratisDisponible", trialPlanesPago != null && trialPlanesPago.disponible(empresa));

        if (plan != null) {
            info.put("maxUsuarios",    plan.getMaxUsuarios());
            info.put("maxProductos",   plan.getMaxProductos());
            info.put("maxBodegas",     plan.getMaxBodegas());
            info.put("maxCajas",       plan.getMaxCajas());
            info.put("maxCreditosAi",  plan.getMaxCreditosAi());
            info.put("comisionPorcentaje", plan.getComisionPorcentaje());
            // V185: ya no hay mínimo por venta; se mantiene la clave en 0 por compatibilidad del contrato.
            info.put("comisionMinimaCrc", 0L);
            info.put("diaCobro", empresa.getDiaCobro());
            info.put("frecuenciaPayout", empresa.getFrecuenciaPayout());
        }

        java.util.Set<String> flagsEmpresa = flagService.getFlagsActivosParaEmpresa(empresaId);
        boolean membresiaActiva = !MembresiaPlan.sinConfirmar(empresa.getEstadoPlan());
        Map<String, Boolean> features = new HashMap<>();
        features.put("pos",      membresiaActiva && (planTiene(plan, "pos") || flagsEmpresa.contains("pos")));
        features.put("crm",      membresiaActiva && (planTiene(plan, "crm") || flagsEmpresa.contains("crm")));
        features.put("compras",  membresiaActiva && (planTiene(plan, "compras") || flagsEmpresa.contains("compras")));
        features.put("reportes", membresiaActiva && (planTiene(plan, "reportes") || flagsEmpresa.contains("reportes")));
        features.put("ai",       membresiaActiva && (planTiene(plan, "ai") || flagsEmpresa.contains("ai_copilot")));
        features.put("api",      membresiaActiva && (planTiene(plan, "api") || flagsEmpresa.contains("api_keys")));
        features.put("facturacion_electronica", membresiaActiva && flagsEmpresa.contains("facturacion_electronica"));
        features.put("mobile_pos",    membresiaActiva && flagsEmpresa.contains("mobile_pos"));
        features.put("self_checkout", membresiaActiva && flagsEmpresa.contains("self_checkout"));
        features.put("split_payments", membresiaActiva && flagsEmpresa.contains("split_payments"));
        features.put("white_label",   membresiaActiva && flagsEmpresa.contains("white_label"));
        info.put("features", features);

        return info;
    }

    public boolean planTiene(Plan plan, String feature) {
        if (plan == null) return false;
        return switch (feature) {
            case "pos"      -> Boolean.TRUE.equals(plan.getTienePos());
            case "crm"      -> Boolean.TRUE.equals(plan.getTieneCrm());
            case "compras"  -> Boolean.TRUE.equals(plan.getTieneCompras());
            case "reportes" -> Boolean.TRUE.equals(plan.getTieneReportes());
            case "ai"       -> Boolean.TRUE.equals(plan.getTieneAi());
            case "api"      -> Boolean.TRUE.equals(plan.getTieneApi());
            default         -> false;
        };
    }
}
