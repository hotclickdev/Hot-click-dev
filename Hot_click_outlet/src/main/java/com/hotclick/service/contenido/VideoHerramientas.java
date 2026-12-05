package com.hotclick.service.contenido;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Acceso a ffprobe y ffmpeg. Es una interfaz para poder probar el resto del flujo con un doble, sin binarios.
 * La implementación real es {@link FfmpegVideoHerramientas}.
 */
public interface VideoHerramientas {

    /** False si ffmpeg o ffprobe no están en este entorno: la subida de archivos responde 503 y el resto funciona. */
    boolean disponible();

    /** Lee formato, duración y resolución. Lanza {@link IOException} si el archivo no es un video legible. */
    SondaVideo sondear(Path archivo) throws IOException;

    /** Un fotograma como JPEG (lado mayor ya reducido) en el segundo indicado. */
    byte[] fotograma(Path archivo, double segundo) throws IOException;
}
