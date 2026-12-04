package com.hotclick.service.contenido;

/**
 * Lo que ffprobe dice de un archivo de video. Ancho, alto, códec y duración son de la PRIMERA pista de video, la misma
 * que ffmpeg usa para sacar los fotogramas ({@code -map 0:v:0}).
 *
 * @param formato             nombre del contenedor según ffprobe (por ejemplo "mov,mp4,m4a,3gp,3g2,mj2" o "matroska,webm")
 * @param duracionSegundos    la mayor entre la duración de la pista de video y la del contenedor; 0 si no se pudo leer
 * @param ancho               ancho de la pista de video (0 si no hay)
 * @param alto                alto de la pista de video (0 si no hay)
 * @param pistasVideo         cantidad de pistas de video (solo se acepta una)
 * @param pistasNoPermitidas  pistas que no son de video ni de audio (datos, subtítulos, adjuntos)
 * @param codec               códec de la pista de video (por ejemplo "h264"); vacío si no hay
 */
public record SondaVideo(String formato, double duracionSegundos, int ancho, int alto,
                         int pistasVideo, int pistasNoPermitidas, String codec) {

    public boolean tieneVideo() {
        return pistasVideo > 0;
    }
}
