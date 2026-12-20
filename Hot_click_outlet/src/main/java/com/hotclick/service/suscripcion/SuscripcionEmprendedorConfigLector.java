package com.hotclick.service.suscripcion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Lee la config V300. Cualquier fallo (columna ausente, BD caída) devuelve APAGADA: nunca se cobra por error de lectura. */
@Component
public class SuscripcionEmprendedorConfigLector {

    private static final Logger log = LoggerFactory.getLogger(SuscripcionEmprendedorConfigLector.class);

    private final JdbcTemplate jdbc;

    public SuscripcionEmprendedorConfigLector(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public SuscripcionEmprendedorConfig leer() {
        try {
            return jdbc.query(
                "SELECT suscripcion_emprendedor_enabled, suscripcion_emprendedor_monto_crc, "
                    + "suscripcion_emprendedor_dias_gracia, suscripcion_emprendedor_dias_gratis, "
                    + "suscripcion_emprendedor_exigir_pago, suscripcion_emprendedor_aviso_previo_dias, suscripcion_emprendedor_encendido_desde FROM hot_click_config_fiscal_tb WHERE id = 1",
                rs -> rs.next()
                    ? new SuscripcionEmprendedorConfig(rs.getBoolean(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getBoolean(5),
                        rs.getInt(6), rs.getObject(7, java.time.LocalDate.class))
                    : SuscripcionEmprendedorConfig.APAGADA);
        } catch (RuntimeException e) {
            log.warn("[suscripcion-emprendedor] no se pudo leer la config, queda apagada: {}", e.getClass().getSimpleName());
            return SuscripcionEmprendedorConfig.APAGADA;
        }
    }

    /** Anota el día en que se vio encendido por primera vez (solo si aún no hay fecha). Lo llama el job. */
    public void marcarEncendido(java.time.LocalDate hoy) {
        jdbc.update("UPDATE hot_click_config_fiscal_tb SET suscripcion_emprendedor_encendido_desde = ? "
            + "WHERE id = 1 AND suscripcion_emprendedor_encendido_desde IS NULL", hoy);
    }

    /** Al apagarse se borra la fecha: un encendido posterior vuelve a dar aviso previo a los negocios antiguos. */
    public void limpiarEncendido() {
        jdbc.update("UPDATE hot_click_config_fiscal_tb SET suscripcion_emprendedor_encendido_desde = NULL "
            + "WHERE id = 1 AND suscripcion_emprendedor_encendido_desde IS NOT NULL");
    }
}
