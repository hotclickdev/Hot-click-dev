package com.hotclick.service.suscripcion;

import com.hotclick.model.Empresa;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * Reglas puras (sin BD ni reloj propio) de la mensualidad opcional del plan Emprendedor.
 * <ul>
 *   <li>Mes de gracia: el cobro empieza {@code diasGracia} días después del alta real (fecha de aprobación; si falta,
 *       la de registro), contados por días corridos para no depender del largo del mes (29/30/31).</li>
 *   <li>Solo aplica a un negocio Emprendedor sano: activo, plan ACTIVO, sin trial de cupo, sin suspensión.</li>
 *   <li>Los días gratis se dan una sola vez por negocio y solo cuando el cobro empieza.</li>
 * </ul>
 */
public final class SuscripcionEmprendedorPolicy {

    private SuscripcionEmprendedorPolicy() {}

    /** Alta real del negocio en fecha de Costa Rica (los LocalDateTime de la entidad ya están en hora de CR). */
    public static LocalDate altaReal(Empresa e) {
        if (e == null) return null;
        if (e.getFechaAprobacion() != null) return e.getFechaAprobacion().toLocalDate();
        return e.getFechaRegistro() == null ? null : e.getFechaRegistro().toLocalDate();
    }

    /** Primer día en que corresponde cobrar; null si no hay fecha de alta (fail-closed: no se cobra). */
    public static LocalDate cobroCorrespondeDesde(Empresa e, int diasGracia) {
        LocalDate alta = altaReal(e);
        return alta == null ? null : alta.plusDays(Math.max(0, diasGracia));
    }

    /** Negocio Emprendedor en estado normal, sin trial de cupo ni suspensión ni plan de pago. */
    public static boolean esCandidata(Empresa e) {
        if (e == null || e.getPlanSaas() == null) return false;
        if (!"EMPRENDEDOR".equals(e.getPlanSaas().toUpperCase(Locale.ROOT))) return false;
        if (!"ACTIVO".equals(e.getEstadoEmpresa())) return false;
        if (!"ACTIVO".equals(e.getEstadoPlan())) return false;
        return !TrialEmprendedorService.tuvoTrial(e);
    }

    /** true si hoy ya cumplió el mes de gracia y no se le ha empezado a cobrar. */
    public static boolean debeEmpezarCobro(Empresa e, LocalDate hoy, int diasGracia) {
        if (!esCandidata(e) || e.getSuscripcionEmprendedorCobroDesde() != null) return false;
        LocalDate desde = cobroCorrespondeDesde(e, diasGracia);
        return desde != null && !hoy.isBefore(desde);
    }

    /**
     * Días gratis al empezar el cobro: los configurados solo si el negocio nunca recibió «primer mes gratis» ni activó
     * antes un plan de pago o Emprendedor; si no, 0 (cobro inmediato). Nunca se repiten.
     */
    public static int diasGratisAlEmpezar(Empresa e, int diasGratis, boolean tuvoHistorialDePago) {
        if (e == null || diasGratis <= 0 || tuvoHistorialDePago || e.getPrimerMesGratisUsadoEn() != null) return 0;
        return diasGratis;
    }

    /** Días gratis que le quedan (0 si no hay fecha o ya pasó): es el trialPeriodDays a mandar a ONVO. */
    public static int diasGratisRestantes(Empresa e, LocalDate hoy) {
        if (e == null || e.getSuscripcionEmprendedorGratisHasta() == null) return 0;
        return (int) Math.max(0, ChronoUnit.DAYS.between(hoy, e.getSuscripcionEmprendedorGratisHasta()));
    }

    /** true si el cobro ya empezó y los días gratis (si hubo) ya terminaron. */
    public static boolean gratisTerminado(Empresa e, LocalDate hoy) {
        if (e == null || e.getSuscripcionEmprendedorCobroDesde() == null) return false;
        LocalDate hasta = e.getSuscripcionEmprendedorGratisHasta();
        LocalDate ultimo = hasta == null ? e.getSuscripcionEmprendedorCobroDesde().minusDays(1) : hasta;
        return hoy.isAfter(ultimo);
    }
}
