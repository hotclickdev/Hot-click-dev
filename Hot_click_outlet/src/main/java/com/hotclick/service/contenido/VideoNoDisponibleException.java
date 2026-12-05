package com.hotclick.service.contenido;

/** ffmpeg/ffprobe no están en este entorno: la subida de videos como archivo responde 503; el resto del contenido sigue. */
public class VideoNoDisponibleException extends RuntimeException {

    public static final String MENSAJE = "La subida de videos no está disponible por ahora. Podés pegar un enlace de YouTube, Instagram o TikTok.";

    public VideoNoDisponibleException() {
        super(MENSAJE);
    }
}
