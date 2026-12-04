package com.hotclick.service.contenido;

import com.hotclick.service.SupabaseStorageService;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** {@link AlmacenVideoContenido} sobre el almacenamiento S3/OCI de la plataforma. */
@Component
public class S3AlmacenVideoContenido implements AlmacenVideoContenido {

    private final SupabaseStorageService storage;

    public S3AlmacenVideoContenido(SupabaseStorageService storage) {
        this.storage = storage;
    }

    @Override
    public void guardar(Path video, String clave, String contentType, byte[] posterJpeg, boolean publico) throws IOException {
        Path poster = Files.createTempFile("hc-poster-", ".jpg");
        try {
            Files.write(poster, posterJpeg);
            String clavePoster = AlmacenVideoContenido.clavePoster(clave);
            if (publico) {
                storage.subirVideoPublico(video, clave, contentType);
                storage.subirVideoPublico(poster, clavePoster, "image/jpeg");
            } else {
                storage.subirVideoPrivado(video, clave, contentType);
                storage.subirVideoPrivado(poster, clavePoster, "image/jpeg");
            }
        } finally {
            Files.deleteIfExists(poster);
        }
    }

    @Override
    public Estado estado(String clave) {
        if (storage.existeVideoPublico(clave)) return Estado.PUBLICO;
        return storage.existeVideoPrivado(clave) ? Estado.PRIVADO : Estado.NO_EXISTE;
    }

    @Override
    public void publicar(String clave, String contentType) throws IOException {
        storage.publicarVideoPrivado(clave, contentType);
        storage.publicarVideoPrivado(AlmacenVideoContenido.clavePoster(clave), "image/jpeg");
    }

    @Override
    public void eliminar(String clave) {
        storage.eliminarVideo(clave);
        storage.eliminarVideo(AlmacenVideoContenido.clavePoster(clave));
    }

    @Override
    public String urlPublica(String clave) {
        return storage.urlPublicaDeClave(clave);
    }

    @Override
    public String urlFirmada(String clave, java.time.Duration duracion) {
        try {
            return storage.urlFirmada(clave, duracion);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
