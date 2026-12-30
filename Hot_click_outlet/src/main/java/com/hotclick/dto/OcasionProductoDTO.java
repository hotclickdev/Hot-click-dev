package com.hotclick.dto;

/**
 * Producto de vitrina de una ocasión. Sin contacto del negocio. {@code precio} es el que se cobra (con la oferta
 * aplicada); {@code precioAnterior} solo viene si hay oferta vigente; en los «a cotizar» el precio es null y
 * {@code aCotizar} es true.
 */
public record OcasionProductoDTO(Long id, String nombre, Integer precio, Integer precioAnterior, boolean aCotizar,
                                 String imagenUrl, String negocioSlug, String negocioNombre) {
}
