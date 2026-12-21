package com.hotclick.service.suscripcion;

import java.time.LocalDate;

/**
 * Configuración de la mensualidad opcional del plan Emprendedor (V300, fila id=1 de hot_click_config_fiscal_tb).
 * Valores fuera de rango se normalizan a lo más conservador; {@link #APAGADA} es lo que se usa si la lectura falla.
 * {@code encendidoDesde} es el día en que el job vio el interruptor encendido por primera vez (lo escribe el propio job
 * y lo borra al apagarse): los negocios con alta anterior a esa fecha empiezan a cobrarse {@code avisoPrevioDias}
 * después de ella.
 */
public record SuscripcionEmprendedorConfig(boolean enabled, int montoCrc, int diasGracia, int diasGratis,
                                           boolean exigirPago, int avisoPrevioDias, LocalDate encendidoDesde) {

    static final int MAX_DIAS = 365;
    static final int MAX_GRATIS = 60;

    /** Apagada: con esto el sistema se comporta como antes de V300. */
    public static final SuscripcionEmprendedorConfig APAGADA = new SuscripcionEmprendedorConfig(false, 5000, 30, 10, false);

    public SuscripcionEmprendedorConfig {
        diasGracia = Math.min(Math.max(diasGracia, 0), MAX_DIAS);
        diasGratis = Math.min(Math.max(diasGratis, 0), MAX_GRATIS);
        avisoPrevioDias = Math.min(Math.max(avisoPrevioDias, 0), MAX_DIAS);
        if (montoCrc <= 0) {
            enabled = false; // sin monto válido no se muestra ni se cobra nada
        }
    }

    public SuscripcionEmprendedorConfig(boolean enabled, int montoCrc, int diasGracia, int diasGratis, boolean exigirPago) {
        this(enabled, montoCrc, diasGracia, diasGratis, exigirPago, 30, null);
    }

    public SuscripcionEmprendedorConfig conEncendidoDesde(LocalDate fecha) {
        return new SuscripcionEmprendedorConfig(enabled, montoCrc, diasGracia, diasGratis, exigirPago, avisoPrevioDias, fecha);
    }
}
