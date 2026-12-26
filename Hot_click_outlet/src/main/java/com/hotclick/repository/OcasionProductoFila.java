package com.hotclick.repository;

/** Fila de vitrina de un producto de una ocasión: nunca lleva datos de contacto del negocio. */
public interface OcasionProductoFila {
    Long getId();
    String getNombre();
    Integer getPrecio();
    Integer getPrecioAnterior();
    Boolean getCotizar();
    String getImagenUrl();
    String getNegocioSlug();
    String getNegocioNombre();
}
