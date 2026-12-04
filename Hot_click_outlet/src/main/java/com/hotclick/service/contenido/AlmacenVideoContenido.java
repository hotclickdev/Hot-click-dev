package com.hotclick.service.contenido;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Dónde viven los videos subidos. Un video aprobado por el filtro vive en el bucket público; uno en duda, en el
 * privado hasta que un admin lo apruebe. La clave es {@code contenido/videos/{empresaId}/{uuid}.{ext}} y el póster
 * comparte clave con extensión {@code .jpg}.
 */
public interface AlmacenVideoContenido {

    /** True si el bucket privado es distinto del público. Si no lo es, un video en revisión quedaría público: no se sube nada. */
    boolean bucketPrivadoSeparado();

    void guardar(Path video, String clave, String contentType, byte[] posterJpeg, boolean publico) throws IOException;

    /** Pasa video y póster del bucket privado al público. */
    void publicar(String clave, String contentType) throws IOException;

    void eliminar(String clave);

    String urlPublica(String clave);

    /** URL firmada de vida corta para que un admin vea un video que aún está en el bucket privado; null si no se puede firmar. */
    String urlFirmada(String clave, java.time.Duration duracion);

    static String clavePoster(String claveVideo) {
        int punto = claveVideo.lastIndexOf('.');
        return (punto > claveVideo.lastIndexOf('/') ? claveVideo.substring(0, punto) : claveVideo) + ".jpg";
    }
}
