package com.hotclick.service.moderacion;

/** Un clasificador de imágenes. Recibe una versión reducida (máx. 768 px, JPEG, sin metadatos). */
public interface ProveedorModeracionImagen {

    String nombre();

    boolean configurado();

    /** Nunca lanza: un error se devuelve como {@link ResultadoProveedor#error}. */
    ResultadoProveedor analizar(byte[] jpegReducido);
}
