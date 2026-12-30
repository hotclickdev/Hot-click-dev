package com.hotclick.service.moderacion;

/**
 * El filtro de imágenes (modo activo) rechazó la foto. Extiende {@link IllegalArgumentException}
 * para que los controladores de subida existentes respondan 400 sin cambios.
 * El mensaje es genérico por categoría: nunca incluye puntajes (para no enseñar a esquivar el filtro).
 */
public class ImagenRechazadaException extends IllegalArgumentException {

    private final String motivo;

    public ImagenRechazadaException(String motivo) {
        super("Imagen rechazada: " + motivo);
        this.motivo = motivo;
    }

    /** Solo el motivo, sin el prefijo "Imagen rechazada: ". */
    public String getMotivo() {
        return motivo;
    }
}
