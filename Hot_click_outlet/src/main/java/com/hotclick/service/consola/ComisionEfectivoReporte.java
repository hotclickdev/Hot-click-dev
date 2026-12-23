package com.hotclick.service.consola;

import com.hotclick.service.AggregatorService;
import com.hotclick.service.negocio.PlanPublico;
import com.hotclick.service.wallet.AggregatorCommissionMath;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Análisis de cuánto sería la comisión por ventas en efectivo que registra el negocio. Decisión del dueño (2026-12-22):
 * mismo costo y mismo porcentaje que una venta con tarjeta, así que usa el cálculo de {@link AggregatorService} (plan más
 * el extra fiscal vigente, sobre el total menos el envío, redondeado por pedido). SOLO LECTURA: no cobra, no guarda nada
 * y no toca billeteras.
 *
 * <p>Cuenta ventas de caja y retiros en tienda pagados en efectivo y ya entregados. Quedan fuera los pedidos y negocios de
 * prueba, lo anulado, devuelto o cancelado y la contra entrega con mensajero (esa ya paga la comisión del plan).
 */
@Service
public class ComisionEfectivoReporte {

    public static final int MAX_DIAS = 366;

    /** Una fila por negocio, canal e importe: el redondeo es por pedido, como en la tarjeta. */
    private static final String SQL = """
        SELECT v.empresa_id, v.nombre, v.plan_nombre, v.canal, v.base, COUNT(*) AS ventas
          FROM (SELECT e.id_empresa AS empresa_id,
                       COALESCE(NULLIF(e.nombre_comercial, ''), e.nombre_empresa) AS nombre,
                       pl.nombre AS plan_nombre,
                       CASE WHEN UPPER(p.origen) = 'POS' THEN 'CAJA' ELSE 'RETIRO' END AS canal,
                       p.total_pedido - LEAST(GREATEST(COALESCE(p.costo_envio, 0), 0), p.total_pedido) AS base
                  FROM hot_click_pedido_tb p
                  JOIN hot_click_empresa_tb e ON e.id_empresa = p.fk_id_empresa
                  LEFT JOIN hot_click_plan_tb pl ON pl.id_plan = e.fk_id_plan
                 WHERE p.fecha_pedido >= ? AND p.fecha_pedido < ?
                   AND UPPER(p.metodo_pago) = 'EFECTIVO'
                   AND p.estado_pedido IN ('ENTREGADO', 'COMPLETADO')
                   AND (UPPER(p.origen) = 'POS' OR UPPER(p.metodo_envio) = 'RETIRO_EN_TIENDA')
                   AND p.es_prueba = FALSE AND e.es_prueba = FALSE AND p.total_pedido > 0) v
         GROUP BY v.empresa_id, v.nombre, v.plan_nombre, v.canal, v.base
         ORDER BY v.nombre, v.empresa_id, v.canal
         LIMIT ?
        """;

    private final JdbcTemplate jdbc;
    private final AggregatorService aggregator;
    private final int maxFilas;

    /** {@code maxFilas}: tope de importes distintos (por negocio y canal) que se traen a memoria en una consulta. */
    public ComisionEfectivoReporte(JdbcTemplate jdbc, AggregatorService aggregator,
                                   @Value("${hotclick.comision-efectivo.max-filas:20000}") int maxFilas) {
        this.jdbc = jdbc;
        this.aggregator = aggregator;
        this.maxFilas = maxFilas;
    }

    /** El período pasa el tope: se rechaza entero, porque un total recortado parecería completo. */
    public static class DemasiadasVentasException extends RuntimeException {
        public DemasiadasVentasException() {
            super("Hay demasiadas ventas en ese período. Elegí uno más corto.");
        }
    }

    /** Una línea por negocio y canal (CAJA o RETIRO). {@code comision} es una estimación, no un cobro. */
    public record Linea(Long empresaId, String nombre, String plan, String canal, long ventas, long base,
                        BigDecimal porcentaje, long comision) {}

    private record Fila(Long empresaId, String nombre, String plan, String canal, long base, long ventas) {}

    private record Clave(Long empresaId, String canal) {}

    @Transactional(readOnly = true)
    public Map<String, Object> periodo(LocalDate desde, LocalDate hasta) {
        if (hasta.isBefore(desde) || ChronoUnit.DAYS.between(desde, hasta) >= MAX_DIAS) {
            throw new IllegalArgumentException("El período va de 1 a " + MAX_DIAS + " días.");
        }
        List<Fila> filas = jdbc.query(SQL, (rs, n) -> new Fila(rs.getLong("empresa_id"),
                rs.getString("nombre"), rs.getString("plan_nombre"), rs.getString("canal"), rs.getLong("base"),
                rs.getLong("ventas")),
            desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay(), maxFilas + 1);
        if (filas.size() > maxFilas) throw new DemasiadasVentasException();
        List<Linea> lineas = agrupar(filas);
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

    private List<Linea> agrupar(List<Fila> filas) {
        // El porcentaje no depende del monto: se leen todos los negocios juntos, no uno por uno.
        Map<Long, BigDecimal> tasas = aggregator.porcentajesPorEmpresa(
            filas.stream().map(Fila::empresaId).collect(Collectors.toSet()));
        return filas.stream()
            .collect(Collectors.groupingBy(f -> new Clave(f.empresaId(), f.canal()), LinkedHashMap::new, Collectors.toList()))
            .values().stream()
            .map(grupo -> linea(grupo, tasas.get(grupo.get(0).empresaId())))
            .toList();
    }

    private static Linea linea(List<Fila> grupo, BigDecimal tasa) {
        Fila f = grupo.get(0);
        long ventas = grupo.stream().mapToLong(Fila::ventas).sum();
        long base = grupo.stream().mapToLong(x -> x.base() * x.ventas()).sum();
        long comision = grupo.stream().mapToLong(x -> x.ventas()
            * AggregatorCommissionMath.calcular(x.base(), tasa, false, 0, 0).totalComision()).sum();
        return new Linea(f.empresaId(), f.nombre(), PlanPublico.de(f.plan()), f.canal(), ventas, base, tasa, comision);
    }
}
