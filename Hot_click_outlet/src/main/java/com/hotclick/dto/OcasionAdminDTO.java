package com.hotclick.dto;

/** Ocasión tal como la ve el administrador (incluye activa/inactiva y orden). */
public record OcasionAdminDTO(Long id, String slug, String nombreEs, String nombreEn, String nombrePt,
                              String icono, Integer orden, Boolean activo) {
}
