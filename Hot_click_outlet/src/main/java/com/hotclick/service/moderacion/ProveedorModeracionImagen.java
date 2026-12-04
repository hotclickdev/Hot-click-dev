package com.hotclick.service.moderacion;

/** Un clasificador de imágenes. Recibe una versión reducida (máx. 768 px, JPEG, sin metadatos). */
public interface ProveedorModeracionImagen {

    String nombre();

    boolean configurado();

    /** Nunca lanza: un error se devuelve como {@link ResultadoProveedor#error}. */
    ResultadoProveedor analizar(byte[] jpegReducido);

    /**
     * Igual que {@link #analizar(byte[])} pero sabiendo para qué se mira la imagen. Por defecto ignora el contexto:
     * solo los proveedores que aportan señales extra para el contenido de las tiendas lo reemplazan.
     */
    default ResultadoProveedor analizar(byte[] jpegReducido, ContextoModeracion contexto) {
        return analizar(jpegReducido);
    }
}
