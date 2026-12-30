package com.hotclick.exception;

import java.util.Map;

/**
 * El cajero intentó vender sin un turno de caja abierto en este negocio (400). Es un {@link IllegalStateException}
 * para no cambiar el contrato de los catch existentes, pero lleva un código estable ({@link #CODIGO}) que la
 * caja usa para mandar al paso de apertura en vez de depender del texto del mensaje.
 */
public class TurnoCajaRequeridoException extends IllegalStateException {

    public static final String CODIGO = "POS_TURNO_REQUERIDO";
    public static final String MSG_SIN_TURNO = "Abrí caja antes de vender: no tenés un turno abierto.";
    public static final String MSG_TURNO_OTRO_NEGOCIO = "Tu turno abierto es de otro negocio. Cerralo y abrí caja en este.";

    public TurnoCajaRequeridoException(String mensaje) {
        super(mensaje);
    }

    /** Cuerpo {@code data} de la respuesta de error: solo el código estable, nada interno. */
    public static Map<String, Object> datos() {
        return Map.of("codigo", CODIGO);
    }
}
