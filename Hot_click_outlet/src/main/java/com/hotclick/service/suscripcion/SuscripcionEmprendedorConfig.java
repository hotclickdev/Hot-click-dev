package com.hotclick.service.suscripcion;

/**
 * Configuración de la mensualidad opcional del plan Emprendedor (V300, fila id=1 de hot_click_config_fiscal_tb).
 * Valores fuera de rango se normalizan a lo más conservador; {@link #APAGADA} es lo que se usa si la lectura falla.
 */
public record SuscripcionEmprendedorConfig(boolean enabled, int montoCrc, int diasGracia, int diasGratis,
                                           boolean exigirPago) {

    static final int MAX_DIAS = 365;
    static final int MAX_GRATIS = 60;

    /** Apagada: con esto el sistema se comporta como antes de V300. */
    public static final SuscripcionEmprendedorConfig APAGADA = new SuscripcionEmprendedorConfig(false, 5000, 30, 10, false);

    public SuscripcionEmprendedorConfig {
        diasGracia = Math.min(Math.max(diasGracia, 0), MAX_DIAS);
        diasGratis = Math.min(Math.max(diasGratis, 0), MAX_GRATIS);
        if (montoCrc <= 0) {
            enabled = false; // sin monto válido no se muestra ni se cobra nada
        }
    }
}
