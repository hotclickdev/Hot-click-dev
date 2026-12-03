package com.hotclick.service;

import com.hotclick.model.Suscripcion;
import com.hotclick.service.suscripcion.SuscripcionBillingService;
import com.hotclick.service.suscripcion.SuscripcionOnvoChangeService;
import com.hotclick.service.suscripcion.SuscripcionQueryService;
import com.hotclick.service.suscripcion.SuscripcionRenewalService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
public class SuscripcionService {

    @Autowired private SuscripcionBillingService  billingService;
    @Autowired private SuscripcionQueryService  queryService;
    @Autowired private SuscripcionRenewalService renewalService;
    @Autowired private SuscripcionOnvoChangeService onvoChangeService;

    @Transactional
    public Suscripcion iniciarTrial(Long empresaId) {
        return billingService.iniciarTrial(empresaId);
    }

    /** @return true si quedó cancelada ya (inmediata, o ONVO la reportó cancelada). */
    public boolean cancelar(Long empresaId, boolean inmediata) {
        return billingService.cancelar(empresaId, inmediata);
    }

    @Transactional
    public void aplicarCancelacion(Long empresaId, boolean inmediata) {
        billingService.aplicarCancelacion(empresaId, inmediata);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getSuscripcionInfo(Long empresaId) {
        return queryService.getSuscripcionInfo(empresaId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getFacturas(Long empresaId, int pagina) {
        return queryService.getFacturas(empresaId, pagina);
    }

    @Transactional
    public int expirarTrialsVencidos() {
        return renewalService.expirarTrialsVencidos();
    }

    @Transactional
    public int expirarPastDueVencidos() {
        return renewalService.expirarPastDueVencidos();
    }

    @Transactional
    public int cerrarCancelacionesVencidas() {
        return renewalService.cerrarCancelacionesVencidas();
    }

    public Map<String, Object> cambiarPlanOnvo(Long empresaId, Long planId) {
        return onvoChangeService.cambiarPlan(empresaId, planId);
    }

    /** ALTO-02b: «Completar pago» del aviso de plan pendiente (SDK de ONVO sobre la suscripción incompleta). */
    public Map<String, Object> completarPagoOnvo(Long empresaId) {
        return onvoChangeService.completarPago(empresaId);
    }


    /** S-02/B2: activa/renueva con lo que ONVO confirmó por GET; {@code facturaId} (obligatorio) es la referencia del ledger. */
    /** BAJO: pago de una suscripción ONVO vieja (reemplazada/pendiente de cancelar): se ignora y va a revisión. */
    public boolean ignorarPagoOnvoSuscripcionVieja(String onvoSubId) {
        return onvoChangeService.ignorarPagoDeSuscripcionVieja(onvoSubId);
    }

    public void procesarPagoOnvoVerificado(String onvoSubId, String planNombre, java.time.LocalDate fechaFin, String facturaId,
                                           java.time.LocalDate inicioOnvo) {
        onvoChangeService.procesarPagoOnvoVerificado(onvoSubId, planNombre, fechaFin, facturaId, inicioOnvo);
    }

    /** QA #536: trialing + método de pago confirmado por GET; activa el plan una sola vez. */
    public boolean procesarTrialOnvoVerificado(String onvoSubId, String planNombre, java.time.LocalDate finTrial) {
        return onvoChangeService.procesarTrialOnvoVerificado(onvoSubId, planNombre, finTrial);
    }

    public void procesarRenovacionOnvoFallida(String onvoSubId) {
        onvoChangeService.procesarRenovacionFallida(onvoSubId);
    }

    public void procesarSuscripcionOnvoEliminada(String onvoSubId) {
        onvoChangeService.procesarSuscripcionEliminada(onvoSubId);
    }
}
