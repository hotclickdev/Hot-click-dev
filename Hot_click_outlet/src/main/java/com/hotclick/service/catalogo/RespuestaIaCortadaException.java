package com.hotclick.service.catalogo;

/** La IA llegó al tope de salida: el JSON viene incompleto. Es IllegalArgumentException para que responda 400. */
public class RespuestaIaCortadaException extends IllegalArgumentException {

    public RespuestaIaCortadaException() {
        super("El catálogo es demasiado grande para leerlo de una sola vez. "
            + "Dividilo en partes más pequeñas e importalas por separado.");
    }
}
