package com.hotclick.service.catalogo;

/**
 * La lectura con IA no se completó: se llegó al tope de salida o al plazo de la petición.
 * Es IllegalArgumentException para que responda 400.
 */
public class RespuestaIaCortadaException extends IllegalArgumentException {

    public RespuestaIaCortadaException() {
        super("El catálogo es demasiado grande para leerlo de una sola vez. "
            + "Dividilo en partes más pequeñas e importalas por separado.");
    }

    private RespuestaIaCortadaException(String mensaje) {
        super(mensaje);
    }

    static RespuestaIaCortadaException porTiempo() {
        return new RespuestaIaCortadaException("La lectura del catálogo tardó más de lo permitido. "
            + "Dividilo en partes más pequeñas e importalas por separado.");
    }
}
