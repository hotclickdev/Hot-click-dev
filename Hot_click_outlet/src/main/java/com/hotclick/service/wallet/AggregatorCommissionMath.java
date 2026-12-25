package com.hotclick.service.wallet;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Cálculo puro de comisiones del modelo agregador.
 * El % del plan es all-in (pasarela + margen HotClick).
 * {@code pctGateway} solo reparte contablemente: reserva estimada ONVO vs SaaS.
 */
public final class AggregatorCommissionMath {

    public static final String PLAN_EMPRENDEDOR = "EMPRENDEDOR";

    private AggregatorCommissionMath() {}

    public record Resultado(long comisionSaas, long comisionGw, long neto, long totalComision) {}

    public static Resultado calcular(long bruto,
                                     BigDecimal pctPlan,
                                     boolean aplicaMinimo,
                                     long minimoCrc,
                                     int pctGateway) {
        if (bruto <= 0) {
            return new Resultado(0, 0, 0, 0);
        }

        BigDecimal pct = pctPlan != null ? pctPlan : BigDecimal.ZERO;
        long total = pctDe(bruto, pct);
        if (aplicaMinimo && minimoCrc > 0) {
            total = Math.max(total, minimoCrc);
        }
        if (total >= bruto) {
            return new Resultado(0, 0, 0, total);
        }

        long comGw = Math.min(pctDeEntero(bruto, pctGateway), total);
        long comSaas = total - comGw;
        return new Resultado(comSaas, comGw, bruto - total, total);
    }

    /**
     * Regla única de la base (decisión del dueño, 2026-12-25): la comisión se calcula SIEMPRE sobre el valor de los
     * productos, sin el envío. {@code total} es lo que pagó el comprador (productos con IVA y descuento ya aplicados,
     * más envío); el envío se acota a [0, total].
     */
    public static long baseProductos(long total, long envio) {
        long t = Math.max(0L, total);
        return t - Math.max(0L, Math.min(envio, t));
    }

    /**
     * Comisión de un pedido cuyo cobro lo retuvo ONVO: {@code comision} es lo que le corresponde a HotClick (% sobre
     * los productos); {@code retenidoOnvo} es lo que ONVO retiene de verdad (% sobre el total cobrado, porque el
     * {@code marketplaceAppFee} es un porcentaje de la cuenta y ONVO no lo aplica por rubro); {@code ajusteEnvio} es la
     * diferencia (comisión sobre el envío) que se le devuelve al negocio en su billetera. Siempre
     * {@code retenidoOnvo = comision + ajusteEnvio}. HALF_UP a colones enteros.
     */
    public record RetencionSobreProductos(long comision, long retenidoOnvo, long ajusteEnvio) {}

    public static RetencionSobreProductos retencionSobreProductos(long total, long envio, BigDecimal pct) {
        if (pct == null || pct.signum() <= 0 || total <= 0) return new RetencionSobreProductos(0, 0, 0);
        long comision = pctDe(baseProductos(total, envio), pct);
        long retenido = Math.max(comision, pctDe(total, pct));
        return new RetencionSobreProductos(comision, retenido, retenido - comision);
    }

    public static boolean aplicaMinimoEmprendedor(String nombrePlan) {
        return PLAN_EMPRENDEDOR.equalsIgnoreCase(nombrePlan);
    }

    private static long pctDe(long bruto, BigDecimal pct) {
        return BigDecimal.valueOf(bruto)
            .multiply(pct)
            .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
            .longValue();
    }

    private static long pctDeEntero(long bruto, int pct) {
        return pctDe(bruto, BigDecimal.valueOf(pct));
    }
}
