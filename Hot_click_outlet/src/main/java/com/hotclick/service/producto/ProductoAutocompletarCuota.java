package com.hotclick.service.producto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Cupo diario por negocio de «Autocompletar producto desde foto», ANTES de llamar al modelo. Mismo patrón que
 * {@code AsistenteCuotaDiaria}: contador atómico por día calendario de America/Costa_Rica en
 * {@code hot_click_asistente_cuota_dia_tb} (clave {@code pa:<empresa>}), un UPDATE condicional que no se pasa del
 * tope y devolución del uso si el análisis falla. El estado vive en la base, no en memoria, así que vale con varias
 * instancias. Un error de base propaga: sin contador no se llama al modelo.
 *
 * <p>Tope por negocio: {@code hotclick.producto.autocompletar.cupo-dia} (por defecto 15); 0 o negativo = nadie.
 */
@Component
public class ProductoAutocompletarCuota {

    private static final Logger log = LoggerFactory.getLogger(ProductoAutocompletarCuota.class);

    /** Lo que se puede devolver si el análisis no se pudo hacer. */
    public record Reserva(String clave, LocalDate dia) { }

    private static final String TOMAR =
        "UPDATE hot_click_asistente_cuota_dia_tb SET usos = usos + 1 WHERE clave = ? AND dia = ? AND usos < ?";
    private static final String CREAR =
        "INSERT INTO hot_click_asistente_cuota_dia_tb (clave, dia, usos) VALUES (?, ?, 1)";
    private static final String DEVOLVER =
        "UPDATE hot_click_asistente_cuota_dia_tb SET usos = usos - 1 WHERE clave = ? AND dia = ? AND usos > 0";

    private final JdbcTemplate jdbc;
    private final Clock reloj;
    private final int tope;

    @Autowired
    public ProductoAutocompletarCuota(JdbcTemplate jdbc,
            @Value("${hotclick.producto.autocompletar.cupo-dia:15}") int tope,
            @Value("${asistente.cuota.zona:America/Costa_Rica}") String zona) {
        this(jdbc, Clock.system(zonaSegura(zona)), tope);
    }

    ProductoAutocompletarCuota(JdbcTemplate jdbc, Clock reloj, int tope) {
        this.jdbc = jdbc;
        this.reloj = reloj;
        this.tope = Math.max(0, tope);
    }

    private static ZoneId zonaSegura(String zona) {
        try {
            return ZoneId.of(zona == null || zona.isBlank() ? "America/Costa_Rica" : zona.trim());
        } catch (RuntimeException e) {
            return ZoneId.of("America/Costa_Rica");
        }
    }

    /** La reserva si el negocio aún tiene cupo hoy; {@code null} si ya llegó al tope. */
    public Reserva reservar(Long empresaId) {
        if (tope <= 0 || empresaId == null) return null;
        LocalDate dia = LocalDate.now(reloj);
        String clave = "pa:" + empresaId;
        if (jdbc.update(TOMAR, clave, dia, tope) > 0) return new Reserva(clave, dia);
        try {
            jdbc.update(CREAR, clave, dia);
            return new Reserva(clave, dia);
        } catch (DataIntegrityViolationException existe) {
            // La fila ya existía (o la creó otra petición a la vez): se intenta sumar; 0 filas = tope alcanzado.
            return jdbc.update(TOMAR, clave, dia, tope) > 0 ? new Reserva(clave, dia) : null;
        }
    }

    /** Devuelve el uso de un análisis que no se pudo hacer. Nunca propaga. */
    public void devolver(Reserva reserva) {
        if (reserva == null) return;
        try {
            jdbc.update(DEVOLVER, reserva.clave(), reserva.dia());
        } catch (RuntimeException e) {
            log.debug("[producto-autocompletar] No se pudo devolver cupo: {}", e.getClass().getName());
        }
    }
}
