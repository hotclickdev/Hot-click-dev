package com.hotclick.dto;

import com.hotclick.model.Gasto;
import com.hotclick.model.Usuario;
import org.hibernate.Hibernate;

import java.time.LocalDate;
import java.util.List;

/**
 * Respuesta de {@code /api/gastos}. Solo lo que el negocio necesita ver de un gasto y el nombre de quien lo registró:
 * nunca se serializa la entidad {@link Gasto} (su {@code usuario} es LAZY y arrastraría cédula, notas internas, etc.).
 */
public record GastoDTO(
    Long id,
    String concepto,
    Integer monto,
    String categoria,
    LocalDate fecha,
    String notas,
    String comprobanteUrl,
    String registradoPor
) {

    public static List<GastoDTO> desdeLista(List<Gasto> gastos) {
        return gastos.stream().map(GastoDTO::desde).toList();
    }

    public static GastoDTO desde(Gasto g) {
        return new GastoDTO(
            g.getId(), g.getConcepto(), g.getMonto(), g.getCategoria(), g.getFecha(),
            g.getNotas(), g.getComprobanteUrl(), nombreDe(g.getUsuario()));
    }

    /** Nombre y primer apellido; {@code null} si no hay usuario o su proxy LAZY no está cargado (nunca toca la BD). */
    private static String nombreDe(Usuario u) {
        if (u == null || !Hibernate.isInitialized(u)) return null;
        String nombre = u.getNombre() == null ? "" : u.getNombre().trim();
        String apellido = u.getApellidoPaterno() == null ? "" : u.getApellidoPaterno().trim();
        String completo = (nombre + " " + apellido).trim();
        return completo.isEmpty() ? null : completo;
    }
}
