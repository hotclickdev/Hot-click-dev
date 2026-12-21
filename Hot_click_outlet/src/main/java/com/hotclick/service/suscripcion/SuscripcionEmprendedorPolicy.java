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

    /** Negocio con alta anterior al día en que se encendió el interruptor: recibe aviso previo antes del primer cobro. */
    public static boolean esAntigua(Empresa e, SuscripcionEmprendedorConfig cfg) {
        LocalDate alta = altaReal(e);
        return alta != null && cfg.encendidoDesde() != null && alta.isBefore(cfg.encendidoDesde());
    }

    /**
     * Primer día de cobro. Negocio nuevo: alta + mes de gracia (sin gracia si {@code repetido}: ya usó el beneficio
     * otro negocio de la misma cédula). Negocio antiguo: además nunca antes de encendido + aviso previo. null si no hay alta.
     */
    public static LocalDate cobroProgramado(Empresa e, SuscripcionEmprendedorConfig cfg, boolean repetido) {
        LocalDate alta = altaReal(e);
        if (alta == null) return null;
        LocalDate desde = alta.plusDays(repetido ? 0 : cfg.diasGracia());
        if (esAntigua(e, cfg)) {
            LocalDate conAviso = cfg.encendidoDesde().plusDays(cfg.avisoPrevioDias());
            if (conAviso.isAfter(desde)) desde = conAviso;
        }
        return desde;
    }

    /**
     * true si hay que escribir cobro_desde hoy. Los antiguos se programan de inmediato (así el aviso muestra la fecha
     * futura); los nuevos solo al cumplir su mes de gracia (nada se muestra durante el primer mes).
     */
    public static boolean debeProgramarCobro(Empresa e, LocalDate hoy, SuscripcionEmprendedorConfig cfg, boolean repetido) {
        if (!esCandidata(e) || e.getSuscripcionEmprendedorCobroDesde() != null) return false;
        LocalDate desde = cobroProgramado(e, cfg, repetido);
        if (desde == null) return false;
        return esAntigua(e, cfg) || !hoy.isBefore(altaReal(e).plusDays(repetido ? 0 : cfg.diasGracia()));
    }

    /**
     * Días gratis al empezar el cobro: los configurados solo si el negocio nunca recibió «primer mes gratis» ni activó
     * antes un plan de pago o Emprendedor; si no, 0 (cobro inmediato). Nunca se repiten.
     */
    public static int diasGratisAlEmpezar(Empresa e, int diasGratis, boolean tuvoHistorialDePago) {
        if (e == null || diasGratis <= 0 || tuvoHistorialDePago || e.getPrimerMesGratisUsadoEn() != null) return 0;
        return diasGratis;
    }

    /** Último día sin cobro: el último día gratis, o el día anterior al primer cobro si no hay días gratis. */
    static LocalDate ultimoDiaSinCobro(Empresa e) {
        if (e == null || e.getSuscripcionEmprendedorCobroDesde() == null) return null;
        LocalDate hasta = e.getSuscripcionEmprendedorGratisHasta();
        return hasta != null ? hasta : e.getSuscripcionEmprendedorCobroDesde().minusDays(1);
    }

    /**
     * Días que faltan hasta el último día sin cobro: es el trialPeriodDays a mandar a ONVO, así nunca se cobra antes de
     * la fecha de cobro (ni de los días gratis). 0 si no hay fecha o ya pasó.
     */
    public static int diasHastaPrimerCobro(Empresa e, LocalDate hoy) {
        LocalDate ultimo = ultimoDiaSinCobro(e);
        return ultimo == null ? 0 : (int) Math.max(0, ChronoUnit.DAYS.between(hoy, ultimo));
    }

    /** Días gratis para mostrar: si el cobro aún no empieza, todos los concedidos; si ya empezó, los que quedan. */
    public static int diasGratisRestantes(Empresa e, LocalDate hoy) {
        if (e == null || e.getSuscripcionEmprendedorGratisHasta() == null
            || e.getSuscripcionEmprendedorCobroDesde() == null) {
            return 0;
        }
        LocalDate desde = e.getSuscripcionEmprendedorCobroDesde();
        LocalDate hasta = e.getSuscripcionEmprendedorGratisHasta();
        LocalDate referencia = hoy.isBefore(desde) ? desde.minusDays(1) : hoy;
        return (int) Math.max(0, ChronoUnit.DAYS.between(referencia, hasta));
    }

    /** true si el cobro ya empezó y los días gratis (si hubo) ya terminaron. */
    public static boolean gratisTerminado(Empresa e, LocalDate hoy) {
        LocalDate ultimo = ultimoDiaSinCobro(e);
        return ultimo != null && hoy.isAfter(ultimo);
    }
}
