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
     * Marca el inicio de cobro (una sola vez). cobro_desde = el día que corresponde, pero nunca anterior a hoy (si el
     * interruptor se enciende tarde, los días gratis arrancan hoy y no ya vencidos).
     */
    @Transactional
    public boolean iniciarCobro(Long id, LocalDate hoy, SuscripcionEmprendedorConfig cfg) {
        Empresa e = empresaRepo.findByIdForUpdate(id).orElse(null);
        if (e == null || !SuscripcionEmprendedorPolicy.debeEmpezarCobro(e, hoy, cfg.diasGracia())) return false;
        if (suscripcionRepo.findActivaByEmpresaId(id).isPresent() || suscripcionRepo.tuvoPlanDePago(id)) {
            return false; // nunca a quien ya paga o pagó otro plan
        }
        LocalDate corresponde = SuscripcionEmprendedorPolicy.cobroCorrespondeDesde(e, cfg.diasGracia());
        LocalDate desde = corresponde.isBefore(hoy) ? hoy : corresponde;
        int gratis = SuscripcionEmprendedorPolicy.diasGratisAlEmpezar(e, cfg.diasGratis(),
            suscripcionRepo.tuvoEmprendedorActivado(id));
        LocalDate hasta = gratis > 0 ? desde.plusDays(gratis - 1L) : null;
        int filas = repo.marcarInicioCobro(id, desde, hasta);
        if (filas > 0) evictTenant(id);
        return filas > 0;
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
