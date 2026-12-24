package com.hotclick.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Ocasiones que el administrador fija a un producto (máximo 3; lista vacía las quita). */
public record OcasionesProductoRequest(
        @NotNull @Size(max = 3, message = "Máximo 3 ocasiones por producto") List<@Size(max = 60) String> slugs) {
}
