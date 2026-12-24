package com.hotclick.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Alta o edición de una ocasión. El slug solo se acepta al crear (después es inmutable). */
public record OcasionAdminRequest(
        @Size(max = 60) @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$", message = "Slug inválido") String slug,
        @NotBlank @Size(max = 80) String nombreEs,
        @NotBlank @Size(max = 80) String nombreEn,
        @NotBlank @Size(max = 80) String nombrePt,
        @Size(max = 40) String icono,
        Integer orden,
        Boolean activo) {
}
