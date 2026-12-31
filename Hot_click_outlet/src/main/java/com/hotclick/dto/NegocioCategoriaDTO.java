package com.hotclick.dto;

/**
 * Negocio de la fila «Negocios de esta categoría». Solo datos de vitrina, nunca contacto del vendedor.
 * {@code calificacion} es null si el negocio no tiene reseñas aprobadas.
 */
public record NegocioCategoriaDTO(String slug, String nombre, String logoUrl, String provincia,
                                  long productos, Double calificacion, long resenas) {

    /** Fila de EmpresaRepository.findNegociosDeCategoria: slug, nombre, logo, provincia, productos, promedio, reseñas. */
    public static NegocioCategoriaDTO desdeFila(Object[] fila) {
        long resenas = ((Number) fila[6]).longValue();
        Double calificacion = resenas == 0 || fila[5] == null
            ? null
            : Math.round(((Number) fila[5]).doubleValue() * 10.0) / 10.0;
        return new NegocioCategoriaDTO(
            texto(fila[0]),
            texto(fila[1]),
            texto(fila[2]),
            texto(fila[3]),
            ((Number) fila[4]).longValue(),
            calificacion,
            resenas);
    }

    private static String texto(Object valor) {
        return valor == null ? "" : valor.toString().trim();
    }
}
