package com.hotclick.service.contenido;

import com.hotclick.service.moderacion.PoliticaModeracionImagen;

/**
 * Una foto o un video del espacio de contenido incumple las reglas y se rechaza (HTTP 400). El mensaje es el
 * texto que ve el vendedor, tal cual; {@link #getCodigo()} es la regla, para que el frontend muestre el ejemplo
 * correcto. Nunca lleva puntajes del filtro.
 */
public class ContenidoRechazoException extends IllegalArgumentException {

    public static final String TEXTO_SUPERPUESTO = "TEXTO_SUPERPUESTO";
    public static final String MENORES = "MENORES";
    public static final String CONTENIDO_NO_PERMITIDO = "CONTENIDO_NO_PERMITIDO";

    private final String codigo;

    public ContenidoRechazoException(String motivo) {
        super(motivo);
        this.codigo = codigoDe(motivo);
    }

    public String getCodigo() {
        return codigo;
    }

    static String codigoDe(String motivo) {
        if (PoliticaModeracionImagen.MOTIVO_TEXTO_SUPERPUESTO.equals(motivo)) return TEXTO_SUPERPUESTO;
        if (PoliticaModeracionImagen.MOTIVO_MENORES_CONTENIDO.equals(motivo)
                || PoliticaModeracionImagen.MOTIVO_MENOR.equals(motivo)) return MENORES;
        return CONTENIDO_NO_PERMITIDO;
    }
}
