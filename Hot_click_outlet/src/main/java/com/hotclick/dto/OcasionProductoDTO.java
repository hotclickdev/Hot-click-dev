package com.hotclick.dto;

/** Producto de vitrina de una ocasión. Sin contacto del negocio. */
public record OcasionProductoDTO(Long id, String nombre, Integer precio, String imagenUrl,
                                 String negocioSlug, String negocioNombre) {
}
