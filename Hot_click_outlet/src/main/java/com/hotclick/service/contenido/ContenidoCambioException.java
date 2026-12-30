package com.hotclick.service.contenido;

/** El contenido cambió después de que el admin lo abrió: tiene que volver a revisarlo (409). */
public class ContenidoCambioException extends RuntimeException {

    public static final String CODIGO = "CONTENIDO_CAMBIO";

    public ContenidoCambioException() {
        super("El contenido cambió desde que lo abriste. Recargalo y revisalo de nuevo.");
    }
}
