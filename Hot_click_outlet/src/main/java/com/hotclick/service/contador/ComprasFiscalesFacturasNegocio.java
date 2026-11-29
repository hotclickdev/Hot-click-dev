package com.hotclick.service.contador;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;

/**
 * Compras de HotClick a los negocios según sus facturas (Fase 2, {@code hot_click_factura_negocio_tb}). Agrega en SQL
 * por mes del cierre de la quincena ({@code periodo_hasta}); nunca devuelve filas por negocio ni consulta negocio por
 * negocio.
 * <ul>
 *   <li>Con crédito: factura ACEPTADA con IVA mayor que cero; monto = base (total de la factura menos el IVA), y el
 *       IVA va como acreditable.</li>
 *   <li>Sin crédito: factura ACEPTADA sin IVA, o cualquier período sin factura aceptada (negocio no inscrito, RTS,
 *       vencida, rechazada o pendiente): monto = lo que HotClick le compra al negocio en el período.</li>
 * </ul>
 */
@Component
public class ComprasFiscalesFacturasNegocio implements ComprasFiscalesProvider {

    private static final String SQL = """
        SELECT EXTRACT(MONTH FROM periodo_hasta)::int AS mes,
               COALESCE(SUM(CASE WHEN estado = 'ACEPTADA' AND COALESCE(total_iva_crc, 0) > 0
                                 THEN COALESCE(total_factura_crc, 0) - total_iva_crc ELSE 0 END), 0) AS con_credito,
               COALESCE(SUM(CASE WHEN estado = 'ACEPTADA' AND COALESCE(total_iva_crc, 0) > 0 THEN 0
                                 WHEN estado = 'ACEPTADA' THEN COALESCE(total_factura_crc, monto_crc, 0)
                                 ELSE COALESCE(monto_crc, 0) END), 0) AS sin_credito,
               COALESCE(SUM(CASE WHEN estado = 'ACEPTADA' THEN GREATEST(COALESCE(total_iva_crc, 0), 0) ELSE 0 END), 0) AS iva,
               COUNT(*) AS filas
          FROM hot_click_factura_negocio_tb
         WHERE periodo_hasta >= ? AND periodo_hasta < ?
         GROUP BY 1
         ORDER BY 1
        """;

    private final JdbcTemplate jdbc;

    public ComprasFiscalesFacturasNegocio(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public ResumenCompras mes(YearMonth mes) {
        return rango(mes.atDay(1), mes.plusMonths(1).atDay(1))[mes.getMonthValue() - 1];
    }

    /** Los 12 meses en una sola consulta agrupada. */
    @Override
    public ResumenCompras[] anio(int anio) {
        return rango(LocalDate.of(anio, 1, 1), LocalDate.of(anio + 1, 1, 1));
    }

    private ResumenCompras[] rango(LocalDate desde, LocalDate hasta) {
        ResumenCompras[] r = new ResumenCompras[12];
        Arrays.fill(r, ResumenCompras.SIN_DATOS);
        jdbc.query(SQL, rs -> {
            int m = rs.getInt(1);
            if (m >= 1 && m <= 12) {
                r[m - 1] = new ResumenCompras(rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5) > 0);
            }
        }, desde, hasta);
        return r;
    }
}
