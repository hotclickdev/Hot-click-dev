package com.hotclick.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Encargo en la bandeja del administrador de plataforma. Lleva contacto y nota interna: solo sale por
 * {@code /api/admin/encargos-foto}. El {@code toString} no muestra datos personales por si termina en un log.
 */
public record EncargoFotoAdminDTO(Long id, String estado, String descripcion, Integer cantidad, String presupuesto,
                                  String foto, String nombre, String correo, String telefono, boolean conCuenta,
                                  String notaInterna, String respuesta, LocalDateTime respondidoEn,
                                  LocalDateTime fecha, List<Negocio> negocios) {

    /** Negocio autorizado por el comprador, con el estado del aviso ({@code AUTORIZADO} o {@code ENVIADO}). */
    public record Negocio(String slug, String nombre, String estado) {}

    @Override
    public String toString() {
        return "EncargoFotoAdminDTO[id=" + id + ", estado=" + estado + "]";
    }
}
