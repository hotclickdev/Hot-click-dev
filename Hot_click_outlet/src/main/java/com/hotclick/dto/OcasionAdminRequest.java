package com.hotclick.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Alta o edición de una ocasión. El slug solo se acepta al crear (después es inmutable). */
public record OcasionAdminRequest(
        @Size(max = 60) @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$", message = "Slug inválido") String slug,
        @NotBlank @Size(max = 80) @Pattern(regexp = OcasionAdminRequest.TEXTO_SEGURO, message = "Texto inválido") String nombreEs,
        @NotBlank @Size(max = 80) @Pattern(regexp = OcasionAdminRequest.TEXTO_SEGURO, message = "Texto inválido") String nombreEn,
        @NotBlank @Size(max = 80) @Pattern(regexp = OcasionAdminRequest.TEXTO_SEGURO, message = "Texto inválido") String nombrePt,
        @Size(max = 40) @Pattern(regexp = "^[a-z0-9-]{1,40}$", message = "Ícono inválido") String icono,
        Integer orden,
        Boolean activo) {

    /** Sin '<', '>' ni caracteres de control (el texto podría llegar a HTML, SEO o correo). */
    static final String TEXTO_SEGURO = "^[^<>\\p{Cntrl}]*$";
}
