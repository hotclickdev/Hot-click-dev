package com.hotclick.dto;

import com.hotclick.seo.SeoSlugs;

/** Categoría con productos visibles en el catálogo público; alimenta header, Home, /categorias y /categoria/{slug}. */
public record CategoriaConProductosDTO(Long id, String nombre, long cantidad, String fotoUrl, String slug, long negocios) {

    /** Fila de ProductoRepository.contarCatalogoPublicoPorCategoria: id, nombre, cantidad, foto, slug, negocios. */
    public static CategoriaConProductosDTO desdeFila(Object[] fila) {
        String nombre = (String) fila[1];
        String slug = (String) fila[4];
        return new CategoriaConProductosDTO(
            ((Number) fila[0]).longValue(),
            nombre,
            ((Number) fila[2]).longValue(),
            (String) fila[3],
            slug == null || slug.isBlank() ? SeoSlugs.desde(nombre) : slug,
            ((Number) fila[5]).longValue());
    }
}
