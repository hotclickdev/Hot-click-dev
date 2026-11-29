package com.hotclick.service.contador;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Cupo del Contador IA. La reserva es atómica: en UNA transacción se bloquea la fila única de reglas fiscales
 * ({@code SELECT ... FOR UPDATE}, sirve de candado y funciona con PgBouncer en modo transacción), se cuentan las
 * preguntas del día del ADMIN y el gasto del mes (incluidas las reservas PENDIENTE) y, si hay cupo, se inserta la
 * fila PENDIENTE con el costo máximo estimado. Dos pedidos simultáneos no pueden pasar los dos el último cupo.
 *
 * <p>Después de llamar a la IA, {@link #cerrar} actualiza esa misma fila con el costo real. Si la actualización no
 * llega (caída), la fila conserva el costo reservado: el gasto nunca queda sin registrar.
 */
@Service
public class ContadorCupoService {

    public static final String PENDIENTE = "PENDIENTE";

    /** Resultado de la reserva: {@code id} null si no hubo cupo, con el motivo. */
    public record Reserva(Long id, String rechazo, int restantesHoy) {
        public boolean ok() { return id != null; }
    }

    private final JdbcTemplate jdbc;

    public ContadorCupoService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional
    public Reserva reservar(Long adminId, String pregunta, LocalDate hoy, LocalDateTime ahora, int limiteDia,
                            BigDecimal topeMesUsd, BigDecimal costoReservaUsd) {
        // Candado global corto: la fila id=1 existe siempre después de esta línea.
        ContadorAjustesService.asegurarFila(jdbc);
        jdbc.queryForObject("SELECT id FROM hot_click_config_fiscal_tb WHERE id = 1 FOR UPDATE", Long.class);

        Integer usadas = jdbc.queryForObject("SELECT COUNT(*) FROM hot_click_contador_consulta_tb WHERE admin_id = ? "
            + "AND creado_en >= ? AND estado IN ('OK', 'ERROR', '" + PENDIENTE + "')", Integer.class, adminId, hoy.atStartOfDay());
        int restantes = Math.max(0, limiteDia - (usadas == null ? 0 : usadas));
        if (restantes == 0) return new Reserva(null, "LIMITE_DIA", 0);

        BigDecimal gastado = jdbc.queryForObject("SELECT COALESCE(SUM(costo_usd), 0) FROM hot_click_contador_consulta_tb "
            + "WHERE creado_en >= ?", BigDecimal.class, hoy.withDayOfMonth(1).atStartOfDay());
        BigDecimal g = gastado == null ? BigDecimal.ZERO : gastado;
        if (g.add(costoReservaUsd).compareTo(topeMesUsd) > 0) return new Reserva(null, "TOPE_MES", restantes);

        Long id = jdbc.queryForObject("INSERT INTO hot_click_contador_consulta_tb (admin_id, creado_en, pregunta, estado, costo_usd) "
                + "VALUES (?, ?, ?, '" + PENDIENTE + "', ?) RETURNING id", Long.class,
            adminId, ahora, pregunta, costoReservaUsd.setScale(6, RoundingMode.HALF_UP));
        return new Reserva(id, null, restantes);
    }

    /** Cierra la reserva con el resultado y el costo real. */
    public void cerrar(long id, String estado, String respuesta, String confianza, String fuente, int tokensEntrada,
                       int tokensSalida, double costoUsd) {
        jdbc.update("UPDATE hot_click_contador_consulta_tb SET estado = ?, respuesta = ?, confianza = ?, fuente = ?, "
                + "tokens_entrada = ?, tokens_salida = ?, costo_usd = ? WHERE id = ?",
            estado, respuesta, confianza, fuente, tokensEntrada, tokensSalida,
            BigDecimal.valueOf(costoUsd).setScale(6, RoundingMode.HALF_UP), id);
    }

    /** Registra una pregunta que no llegó a la IA (sin cupo, sin IA o sin tarifa): costo cero. */
    public long registrarSinLlamada(Long adminId, LocalDateTime ahora, String pregunta, String estado, String respuesta) {
        Long id = jdbc.queryForObject("INSERT INTO hot_click_contador_consulta_tb (admin_id, creado_en, pregunta, respuesta, "
                + "confianza, estado, costo_usd) VALUES (?, ?, ?, ?, ?, ?, 0) RETURNING id", Long.class,
            adminId, ahora, pregunta, respuesta, ContadorChatService.NO_SE, estado);
        return id == null ? 0 : id;
    }
}
