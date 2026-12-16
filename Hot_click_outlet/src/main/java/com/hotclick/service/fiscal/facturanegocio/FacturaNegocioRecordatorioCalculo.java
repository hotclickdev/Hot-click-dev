package com.hotclick.service.fiscal.facturanegocio;

import com.hotclick.model.FacturaNegocio;
import com.hotclick.service.contador.ContadorCalculos;
import com.hotclick.service.fiscal.facturanegocio.FacturaNegocioCalculo.Periodo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.util.Set;

/**
 * Reglas puras de los recordatorios de la factura que el negocio le debe a HotClick: cuándo toca avisar, cada cuánto,
 * hasta cuántas veces y el resumen antes del cierre del trimestre. Sin base de datos ni Spring. No hay multas: solo avisos.
 */
public final class FacturaNegocioRecordatorioCalculo {

    /** Días entre un recordatorio automático y el siguiente de la misma factura. */
    public static final int INTERVALO_DIAS = 7;
    /** Tope de recordatorios por factura (cuentan también los que el ADMIN manda a mano). */
    public static final int MAX_RECORDATORIOS = 4;
    /** El resumen del trimestre se arma en los últimos días antes de que cierre. */
    public static final int DIAS_ANTES_CIERRE_TRIMESTRE = 10;
    /** Estados en los que el negocio todavía debe la factura (RECIBIDA ya la subió y espera revisión). */
    public static final Set<String> ADEUDADAS = Set.of(FacturaNegocio.PENDIENTE, FacturaNegocio.RECHAZADA, FacturaNegocio.VENCIDA);

    public static final String TIPO_AVISO_PENDIENTES = "FACTURAS_PENDIENTES";
    public static final String TIPO_AVISO_TRIMESTRE = "FACTURAS_TRIMESTRE";

    private static final BigDecimal CIEN = BigDecimal.valueOf(100);

    /** Totales de lo que falta facturar. El IVA es un estimado con la tarifa general sobre un monto con IVA incluido. */
    public record Resumen(long facturasFaltantes, long negocios, long montoSinFacturarCrc, long ivaSinRespaldarCrc) {}

    private FacturaNegocioRecordatorioCalculo() {}

    /**
     * Toca recordar si la factura sigue adeudada, el plazo ({@code fechaLimite} = cierre de la quincena + días de la
     * regla fiscal) ya pasó, no llegó al tope y el último recordatorio fue hace {@link #INTERVALO_DIAS} días o más.
     */
    public static boolean toca(String estado, LocalDate fechaLimite, int recordatorios, LocalDateTime ultimo,
                               LocalDateTime ahora) {
        if (estado == null || !ADEUDADAS.contains(estado) || fechaLimite == null || ahora == null) return false;
        if (!fechaLimite.isBefore(ahora.toLocalDate())) return false;
        if (recordatorios >= MAX_RECORDATORIOS) return false;
        return ultimo == null || !ultimo.isAfter(corte(ahora));
    }

    /** Un recordatorio enviado en este instante o antes ya permite el siguiente. */
    public static LocalDateTime corte(LocalDateTime ahora) {
        return ahora.minusDays(INTERVALO_DIAS);
    }

    /** IVA incluido en un monto con la tarifa general (13 %): monto × 13 / 113, redondeado al colón. */
    public static long ivaIncluido(long montoConIva) {
        if (montoConIva <= 0) return 0;
        BigDecimal pct = ContadorCalculos.IVA_PCT;
        return BigDecimal.valueOf(montoConIva).multiply(pct)
            .divide(CIEN.add(pct), 0, RoundingMode.HALF_UP).longValueExact();
    }

    public static Resumen resumen(long facturas, long negocios, long montoCrc) {
        long monto = Math.max(0L, montoCrc);
        return new Resumen(Math.max(0L, facturas), Math.max(0L, negocios), monto, ivaIncluido(monto));
    }

    /** Trimestre calendario (ene–mar, abr–jun, jul–set, oct–dic) que contiene el día. */
    public static Periodo trimestreDe(LocalDate dia) {
        LocalDate desde = dia.with(IsoFields.DAY_OF_QUARTER, 1);
        return new Periodo(desde, desde.plusMonths(3).minusDays(1));
    }

    /** Del día {@code hasta − DIAS_ANTES_CIERRE_TRIMESTRE} al último día del trimestre, inclusive. */
    public static boolean tocaResumenTrimestral(LocalDate hoy) {
        long faltan = ChronoUnit.DAYS.between(hoy, trimestreDe(hoy).hasta());
        return faltan >= 0 && faltan <= DIAS_ANTES_CIERRE_TRIMESTRE;
    }

    /** Un aviso de resumen por trimestre (la clave única de la bandeja del ADMIN evita repetirlo). */
    public static String claveTrimestre(Periodo trimestre) {
        return TIPO_AVISO_TRIMESTRE + ":" + trimestre.desde();
    }

    /** Un aviso de facturas vencidas por semana (lunes de esa semana). */
    public static String claveSemanal(LocalDate hoy) {
        return TIPO_AVISO_PENDIENTES + ":" + hoy.with(java.time.DayOfWeek.MONDAY);
    }
}
