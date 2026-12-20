package com.hotclick.service.suscripcion;

import com.hotclick.model.Empresa;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.SuscripcionEmprendedorRepository;
import com.hotclick.repository.SuscripcionRepository;
import com.hotclick.utils.Constants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Pasos de UN negocio de la mensualidad Emprendedor, cada uno en su transacción corta. Va en un bean aparte para que
 * el proxy de Spring aplique {@code @Transactional} cuando lo llama {@link SuscripcionEmprendedorService#procesar}
 * (una auto-invocación dentro de la misma clase no abriría transacción y {@code findByIdForUpdate} no bloquearía).
 */
@Service
public class SuscripcionEmprendedorCobroTx {

    private final SuscripcionEmprendedorRepository repo;
    private final EmpresaRepository empresaRepo;
    private final SuscripcionRepository suscripcionRepo;

    @Autowired(required = false)
    private CacheManager cacheManager;

    /** Plan nuevo elegido sin pagar (cobro pendiente de ONVO): si hay uno, no se exige pago. Opcional. */
    @Autowired(required = false)
    private CobroSuscripcionService cobroSuscripcion;

    public SuscripcionEmprendedorCobroTx(SuscripcionEmprendedorRepository repo, EmpresaRepository empresaRepo,
                                         SuscripcionRepository suscripcionRepo) {
        this.repo = repo;
        this.empresaRepo = empresaRepo;
        this.suscripcionRepo = suscripcionRepo;
    }

    /**
     * Programa el cobro (una sola vez). Nuevo: alta + gracia, nunca anterior a hoy. Antiguo: encendido + aviso previo
     * (se escribe ya, para que el aviso muestre la fecha futura). Sin días gratis (y sin mes de gracia) si otro negocio
     * de la misma cédula ya usó el beneficio; sin días gratis si ya tuvo Emprendedor activado o un plan de pago
     * (esos SÍ pagan). Nunca a quien ya tiene suscripción vigente.
     */
    @Transactional
    public boolean iniciarCobro(Long id, LocalDate hoy, SuscripcionEmprendedorConfig cfg) {
        Empresa e = empresaRepo.findByIdForUpdate(id).orElse(null);
        if (e == null || !SuscripcionEmprendedorPolicy.esCandidata(e)
            || e.getSuscripcionEmprendedorCobroDesde() != null) {
            return false;
        }
        boolean repetido = beneficioYaUsadoPorOtroNegocio(e);
        if (!SuscripcionEmprendedorPolicy.debeProgramarCobro(e, hoy, cfg, repetido)) return false;
        if (suscripcionRepo.findActivaByEmpresaId(id).isPresent()) return false; // ya paga: no se programa nada
        LocalDate programado = SuscripcionEmprendedorPolicy.cobroProgramado(e, cfg, repetido);
        LocalDate desde = programado.isBefore(hoy) ? hoy : programado;
        boolean historial = repetido || suscripcionRepo.tuvoEmprendedorActivado(id) || suscripcionRepo.tuvoPlanDePago(id);
        int gratis = SuscripcionEmprendedorPolicy.diasGratisAlEmpezar(e, cfg.diasGratis(), historial);
        LocalDate hasta = gratis > 0 ? desde.plusDays(gratis - 1L) : null;
        int filas = repo.marcarInicioCobro(id, desde, hasta);
        if (filas > 0) evictTenant(id);
        return filas > 0;
    }

    /** true si otro negocio con la misma cédula (de la empresa o del propietario) ya usó el beneficio. Sin logs de cédulas. */
    boolean beneficioYaUsadoPorOtroNegocio(Empresa e) {
        java.util.Set<String> claves = new java.util.LinkedHashSet<>();
        agregarClaves(claves, e.getRucCedula());
        agregarClaves(claves, e.getCedulaFiscal());
        agregarClaves(claves, e.getCedulaJuridica());
        for (String ident : repo.identificacionesDeUsuarios(e.getId())) agregarClaves(claves, ident);
        if (claves.isEmpty()) return false; // sin cédula no hay vínculo posible (correo y usuario son únicos por cuenta)
        java.time.LocalDateTime alta = e.getFechaAprobacion() != null ? e.getFechaAprobacion() : e.getFechaRegistro();
        if (alta == null) return false;
        return repo.otrosNegociosConCedulaConBeneficio(e.getId(), claves, alta) > 0
            || repo.otrosPropietariosConBeneficio(e.getId(), claves, alta) > 0;
    }

    /** Cédula sin guiones ni espacios (igual que la normalización de las consultas; mínimo 5 caracteres). */
    static void agregarClaves(java.util.Set<String> claves, String valor) {
        if (valor == null) return;
        String limpio = valor.replace("-", "").replace(" ", "");
        if (limpio.length() >= 5) claves.add(limpio);
    }

    /**
     * Pasa a REQUIERE_MEMBRESIA al terminar los días gratis, con 1 día de margen para que llegue el webhook de ONVO.
     * No actúa si hay suscripción vigente (incluye plan pendiente de ONVO) o un plan nuevo elegido sin pagar.
     */
    @Transactional
    public boolean exigirPago(Long id, LocalDate hoy) {
        Empresa e = empresaRepo.findByIdForUpdate(id).orElse(null);
        if (e == null || !SuscripcionEmprendedorPolicy.esCandidata(e)
            || !SuscripcionEmprendedorPolicy.gratisTerminado(e, hoy.minusDays(1))) {
            return false;
        }
        if (suscripcionRepo.findActivaByEmpresaId(id).isPresent()
            || (cobroSuscripcion != null && cobroSuscripcion.planNuevoPendiente(id).isPresent())) {
            return false;
        }
        e.setEstadoPlan(Constants.ESTADO_PLAN_REQUIERE_MEMBRESIA);
        empresaRepo.save(e);
        evictTenant(id);
        return true;
    }

    private void evictTenant(Long empresaId) {
        if (cacheManager == null) return;
        Cache c = cacheManager.getCache("tenantInfo");
        if (c != null) c.evict(empresaId);
    }
}
