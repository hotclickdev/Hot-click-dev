package com.hotclick.service.fiscal.obligacion;

import com.hotclick.model.Pedido;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/** Reglas de plazos y monto de la obligación de factura por pedido. Funciones puras (sin reloj ni base). */
public final class ObligacionFacturaCalculo {

    /** El comprador puede pedir factura (o reembolso) hasta 2 días después de la entrega. */
    public static final int VENTANA_DIAS = 2;
    /** Plazo del negocio para subir el XML, desde que el comprador la pide. */
    public static final int PLAZO_XML_DIAS = 15;
    /** Días sin pagar el enlace, desde el aviso, para suspender. */
    public static final int DIAS_HASTA_SUSPENDER = 5;
    /** Días de suspensión para marcar «a contactar». */
    public static final int DIAS_HASTA_CONTACTAR = 10;
    public static final int[] RECORDATORIOS = {5, 10, 14};

    private ObligacionFacturaCalculo() {}

    /** Último instante en que se puede pedir factura: fin del día (entrega + 2 días). Sin fecha de entrega, no hay ventana. */
    public static LocalDateTime finVentana(LocalDate fechaEntrega) {
        return fechaEntrega == null ? null : fechaEntrega.plusDays(VENTANA_DIAS).atTime(23, 59, 59);
    }

    public static boolean dentroDeVentana(LocalDate fechaEntrega, LocalDateTime ahora) {
        LocalDateTime fin = finVentana(fechaEntrega);
        return fin != null && ahora != null && !ahora.toLocalDate().isBefore(fechaEntrega) && !ahora.isAfter(fin);
    }

    public static LocalDateTime fechaLimite(LocalDateTime solicitadaEn) {
        return solicitadaEn.plusDays(PLAZO_XML_DIAS);
    }

    /** Recargo = porcentaje sobre el total del pedido (con IVA y envío), redondeado a colones. */
    public static long recargo(Pedido pedido, BigDecimal pct) {
        long total = pedido == null || pedido.getTotalPedido() == null ? 0L : pedido.getTotalPedido();
        return recargo(total, pct);
    }

    public static long recargo(long totalCrc, BigDecimal pct) {
        if (totalCrc <= 0 || pct == null || pct.signum() <= 0) return 0L;
        return BigDecimal.valueOf(totalCrc).multiply(pct).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).longValue();
    }

    /** Días enteros (calendario de Costa Rica) entre dos instantes ya expresados en hora local. */
    public static long dias(LocalDateTime desde, LocalDateTime hasta) {
        return ChronoUnit.DAYS.between(desde.toLocalDate(), hasta.toLocalDate());
    }

    /** El mayor recordatorio (5, 10 o 14) ya debido, o 0 si todavía no toca ninguno. */
    public static int recordatorioDebido(LocalDateTime solicitadaEn, LocalDateTime ahora) {
        long d = dias(solicitadaEn, ahora);
        int debido = 0;
        for (int r : RECORDATORIOS) if (d >= r) debido = r;
        return debido;
    }

    public static boolean vencida(LocalDateTime fechaLimite, LocalDateTime ahora) {
        return !ahora.isBefore(fechaLimite);
    }

    public static boolean toca(LocalDateTime desde, int dias, LocalDateTime ahora) {
        return desde != null && !ahora.isBefore(desde.plusDays(dias));
    }
}
