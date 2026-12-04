package com.hotclick.service.contenido;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.UUID;

/**
 * Carpeta propia (solo el dueño la lee y escribe) para los archivos temporales del contenido: videos subidos,
 * fotogramas y salida de ffmpeg. Se evita el directorio temporal compartido del sistema, donde otro usuario del
 * servidor podría leer o cambiar un archivo a medio procesar. La base se configura con
 * {@code hotclick.contenido.tmp-dir} (por defecto, el directorio temporal del sistema). Quien pide el archivo lo borra.
 */
@Component
public class DirectorioTemporal {

    private final Path carpeta;

    @Autowired
    public DirectorioTemporal(@Value("${hotclick.contenido.tmp-dir:${java.io.tmpdir}}") String base) {
        this.carpeta = Path.of(base).resolve("hotclick-contenido");
    }

    private Path asegurar() throws IOException {
        if (!Files.isDirectory(carpeta)) {
            try {
                Files.createDirectories(carpeta, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
            } catch (UnsupportedOperationException e) {
                Files.createDirectories(carpeta); // sistema sin permisos POSIX (Windows de desarrollo)
            }
        }
        return carpeta;
    }

    /** Crea un archivo vacío, legible solo por el dueño en sistemas POSIX. */
    public Path crear(String prefijo, String sufijo) throws IOException {
        return Files.createTempFile(asegurar(), prefijo, sufijo);
    }

    /** Una ruta que todavía no existe dentro de la carpeta (para que otra herramienta cree el archivo). */
    public Path rutaNueva(String prefijo, String sufijo) throws IOException {
        return asegurar().resolve(prefijo + UUID.randomUUID() + sufijo);
    }
}
