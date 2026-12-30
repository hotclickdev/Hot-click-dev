package com.hotclick.service.consola;

import com.hotclick.service.negocio.PlanPublico;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Análisis de cuánto sería la comisión por ventas en efectivo que registra el negocio (opción A del dueño: 3 % Emprendedor,
 * 2 % Pyme, 1,5 % Negocio Plus). SOLO LECTURA: no cobra, no guarda nada y no toca billeteras ni la comisión vigente.
 *
 * <p>Cuenta ventas de caja y retiros en tienda pagados en efectivo y ya entregados. Quedan fuera los pedidos y negocios de
 * prueba, lo anulado, devuelto o cancelado y la contra entrega con mensajero (esa ya paga la comisión del plan).
 * Base: productos menos descuento, sin envío ni IVA. En régimen TRADICIONAL el precio trae el IVA adentro y se le quita;
 * en SIMPLIFICADO el precio no lo incluye ({@code CalculadoraIva}).
 */
@Service
public class ComisionEfectivoReporte {

    public static final int MAX_DIAS = 366;

    private static final BigDecimal CIEN = BigDecimal.valueOf(100);
    static final Map<String, BigDecimal> TASAS = Map.of(
        PlanPublico.EMPRENDEDOR, new BigDecimal("3"),
        PlanPublico.PYME, new BigDecimal("2"),
        PlanPublico.NEGOCIO_PLUS, new BigDecimal("1.5"));

    private static final String SQL = """
        SELECT v.empresa_id, v.nombre, v.plan_nombre, v.canal, COUNT(*) AS ventas, SUM(v.base) AS base
          FROM (SELECT e.id_empresa AS empresa_id,
                       COALESCE(NULLIF(e.nombre_comercial, ''), e.nombre_empresa) AS nombre,
                       pl.nombre AS plan_nombre,
                       CASE WHEN UPPER(p.origen) = 'POS' THEN 'CAJA' ELSE 'RETIRO' END AS canal,
                       ROUND(SUM(CASE WHEN e.regimen_iva = 'TRADICIONAL'
                                      THEN i.subtotal_item * 100.0 / (100 + COALESCE(pr.porcentaje_iva, 0))
                                      ELSE i.subtotal_item * 1.0 END)
                             * (p.subtotal - LEAST(COALESCE(p.descuento_total, 0), p.subtotal)) / p.subtotal) AS base
                  FROM hot_click_pedido_tb p
                  JOIN hot_click_empresa_tb e ON e.id_empresa = p.fk_id_empresa
                  LEFT JOIN hot_click_plan_tb pl ON pl.id_plan = e.fk_id_plan
                  JOIN hot_click_pedido_item_tb i ON i.fk_id_pedido = p.id_pedido
                  JOIN hot_click_producto_tb pr ON pr.id_producto = i.fk_id_producto
                 WHERE p.fecha_pedido >= ? AND p.fecha_pedido < ?
                   AND UPPER(p.metodo_pago) = 'EFECTIVO'
                   AND p.estado_pedido IN ('ENTREGADO', 'COMPLETADO')
                   AND (UPPER(p.origen) = 'POS' OR UPPER(p.metodo_envio) = 'RETIRO_EN_TIENDA')
                   AND p.es_prueba = FALSE AND e.es_prueba = FALSE AND p.subtotal > 0
                 GROUP BY p.id_pedido, e.id_empresa, e.nombre_comercial, e.nombre_empresa, pl.nombre, p.origen,
                          p.subtotal, p.descuento_total) v
         GROUP BY v.empresa_id, v.nombre, v.plan_nombre, v.canal
         ORDER BY v.nombre, v.empresa_id, v.canal
        """;

    private final JdbcTemplate jdbc;

    public ComisionEfectivoReporte(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Una línea por negocio y canal (CAJA o RETIRO). {@code comision} es una estimación, no un cobro. */
    public record Linea(Long empresaId, String nombre, String plan, String canal, long ventas, long base,
                        BigDecimal porcentaje, long comision) {}

    @Transactional(readOnly = true)
    public Map<String, Object> periodo(LocalDate desde, LocalDate hasta) {
        if (hasta.isBefore(desde) || ChronoUnit.DAYS.between(desde, hasta) >= MAX_DIAS) {
            throw new IllegalArgumentException("El período va de 1 a " + MAX_DIAS + " días.");
        }
        List<Linea> lineas = jdbc.query(SQL, (rs, n) -> linea(rs.getLong("empresa_id"), rs.getString("nombre"),
                rs.getString("plan_nombre"), rs.getString("canal"), rs.getLong("ventas"), rs.getBigDecimal("base")),
            desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay());
        Map<String, Object> salida = new LinkedHashMap<>();
        salida.put("desde", desde);
        salida.put("hasta", hasta);
        salida.put("soloAnalisis", true);
        salida.put("ventas", lineas.stream().mapToLong(Linea::ventas).sum());
        salida.put("base", lineas.stream().mapToLong(Linea::base).sum());
        salida.put("comision", lineas.stream().mapToLong(Linea::comision).sum());
        salida.put("lineas", lineas);
        return salida;
    }

    /** Sin plan o con un plan desconocido se estima con la tasa de Emprendedor, el plan de entrada. */
    static Linea linea(Long empresaId, String nombre, String planCrudo, String canal, long ventas, BigDecimal base) {
        String plan = PlanPublico.de(planCrudo);
        BigDecimal tasa = TASAS.get(plan);
        long comision = base.multiply(tasa).divide(CIEN, 0, RoundingMode.HALF_UP).longValue();
        return new Linea(empresaId, nombre, plan, canal, ventas, base.longValue(), tasa, comision);
    }
}
