package com.hotclick.repository;

/** Fila de vitrina de un negocio con productos de una ocasión: sin contacto. */
public interface OcasionNegocioFila {
    String getSlug();
    String getNombre();
    String getLogoUrl();
    String getCategoria();
    Long getProductos();
}
