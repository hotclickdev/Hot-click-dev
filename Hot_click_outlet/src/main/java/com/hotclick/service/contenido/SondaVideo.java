package com.hotclick.service.contenido;

/**
 * Lo que ffprobe dice de un archivo de video.
 *
 * @param formato           nombre del contenedor según ffprobe (por ejemplo "mov,mp4,m4a,3gp,3g2,mj2" o "matroska,webm")
 * @param duracionSegundos  duración total; 0 si no se pudo leer
 * @param ancho             ancho del primer flujo de video (0 si no hay)
 * @param alto              alto del primer flujo de video (0 si no hay)
 * @param tieneVideo        false si el archivo no trae ningún flujo de video
 */
public record SondaVideo(String formato, double duracionSegundos, int ancho, int alto, boolean tieneVideo) {}
