package com.hotclick.dto;

/** Ocasión pública con sus tres nombres; el frontend elige según el idioma. */
public record OcasionDTO(String slug, String nombreEs, String nombreEn, String nombrePt, String icono) {
}
