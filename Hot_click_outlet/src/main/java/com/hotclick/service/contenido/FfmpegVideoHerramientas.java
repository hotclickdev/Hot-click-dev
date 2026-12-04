package com.hotclick.service.contenido;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * ffprobe y ffmpeg con {@link ProcessBuilder}: sin shell (cada argumento va por separado), con tope de tiempo,
 * sin leer de la entrada estándar y con solo el protocolo {@code file} (un archivo que en realidad sea una lista de
 * reproducción o un {@code concat} no puede leer otros archivos ni salir a la red). El demuxer se fuerza según la
 * extensión del archivo temporal (mp4/mov o webm). Los archivos temporales los crea y borra quien llama.
 */
@Component
public class FfmpegVideoHerramientas implements VideoHerramientas {

    private static final Logger log = LoggerFactory.getLogger(FfmpegVideoHerramientas.class);
    private static final int MAX_BYTES_SALIDA = 5 * 1024 * 1024;
    /** Lado mayor del fotograma que sale: AnalizadorImagen lo reduce igual a 768 px. */
    private static final String FILTRO_ESCALA = "scale=w=768:h=768:force_original_aspect_ratio=decrease";

    private final ObjectMapper mapper = new ObjectMapper();

    @Value("${hotclick.contenido.ffmpeg-ruta:ffmpeg}")
    String ffmpeg = "ffmpeg";

    @Value("${hotclick.contenido.ffprobe-ruta:ffprobe}")
    String ffprobe = "ffprobe";

    @Value("${hotclick.contenido.ffmpeg-timeout-segundos:30}")
    long timeoutSegundos = 30;

    private volatile Boolean disponibleCache;

    @Override
    public boolean disponible() {
        Boolean cache = disponibleCache;
        if (cache == null) {
            boolean ok = responde(ffmpeg) && responde(ffprobe);
            disponibleCache = ok;
            if (!ok) log.warn("[contenido] ffmpeg/ffprobe no están disponibles: la subida de videos como archivo responde 503");
            cache = ok;
        }
        return cache;
    }

    private boolean responde(String binario) {
        try {
            ejecutar(List.of(binario, "-version"), 64 * 1024, 10);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    public SondaVideo sondear(Path archivo) throws IOException {
        List<String> cmd = new ArrayList<>(List.of(ffprobe, "-v", "error", "-protocol_whitelist", "file"));
        cmd.addAll(demuxer(archivo));
        cmd.addAll(List.of("-print_format", "json", "-show_entries",
            "format=format_name,duration:stream=codec_type,width,height,duration", "-i", archivo.toString()));
        byte[] salida = ejecutar(cmd, MAX_BYTES_SALIDA, timeoutSegundos);
        try {
            return interpretar(mapper.readTree(salida));
        } catch (IOException e) {
            throw new IOException("ffprobe devolvió algo ilegible");
        }
    }

    static SondaVideo interpretar(JsonNode raiz) {
        String formato = raiz.path("format").path("format_name").asText("");
        double duracion = leerDuracion(raiz.path("format").path("duration"));
        int ancho = 0;
        int alto = 0;
        boolean video = false;
        for (JsonNode flujo : raiz.path("streams")) {
            if (!"video".equals(flujo.path("codec_type").asText())) continue;
            if (!video) {
                video = true;
                ancho = flujo.path("width").asInt(0);
                alto = flujo.path("height").asInt(0);
            }
            if (duracion <= 0) duracion = leerDuracion(flujo.path("duration"));
        }
        return new SondaVideo(formato, duracion, ancho, alto, video);
    }

    private static double leerDuracion(JsonNode nodo) {
        if (nodo.isMissingNode() || nodo.isNull()) return 0;
        try {
            double d = Double.parseDouble(nodo.asText("0"));
            return Double.isFinite(d) && d > 0 ? d : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Override
    public byte[] fotograma(Path archivo, double segundo) throws IOException {
        List<String> cmd = new ArrayList<>(List.of(ffmpeg, "-v", "error", "-nostdin", "-protocol_whitelist", "file"));
        cmd.addAll(List.of("-ss", String.format(Locale.ROOT, "%.3f", Math.max(0, segundo))));
        cmd.addAll(demuxer(archivo));
        cmd.addAll(List.of("-i", archivo.toString(), "-frames:v", "1", "-vf", FILTRO_ESCALA,
            "-f", "image2pipe", "-c:v", "mjpeg", "-q:v", "4", "pipe:1"));
        byte[] jpeg = ejecutar(cmd, MAX_BYTES_SALIDA, timeoutSegundos);
        if (jpeg.length == 0) throw new IOException("ffmpeg no devolvió ningún fotograma");
        return jpeg;
    }

    /** Fuerza el demuxer según la extensión (mp4/mov = mov, webm = matroska): nada de adivinar el formato. */
    private static List<String> demuxer(Path archivo) {
        String nombre = archivo.getFileName().toString().toLowerCase(Locale.ROOT);
        if (nombre.endsWith(".webm")) return List.of("-f", "matroska");
        return List.of("-f", "mov");
    }

    /**
     * Corre el comando sin shell. La salida estándar se lee en paralelo (con tope) para que el proceso no se
     * bloquee; la de errores se descarta. Pasado el tiempo se mata el proceso.
     */
    private static byte[] ejecutar(List<String> cmd, int maxBytes, long timeoutSegundos) throws IOException {
        Process proceso = new ProcessBuilder(cmd)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .redirectInput(ProcessBuilder.Redirect.from(entradaNula()))
            .start();
        CompletableFuture<byte[]> salida = CompletableFuture.supplyAsync(() -> {
            try {
                return proceso.getInputStream().readNBytes(maxBytes + 1);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        try {
            if (!proceso.waitFor(timeoutSegundos, TimeUnit.SECONDS)) {
                throw new IOException("El procesamiento del video tardó demasiado");
            }
            byte[] bytes = salida.get(5, TimeUnit.SECONDS);
            if (proceso.exitValue() != 0) throw new IOException("ffmpeg no pudo leer el archivo");
            if (bytes.length > maxBytes) throw new IOException("La salida de ffmpeg es demasiado grande");
            return bytes;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Procesamiento interrumpido");
        } catch (ExecutionException | TimeoutException e) {
            throw new IOException("No se pudo leer la salida de ffmpeg");
        } finally {
            proceso.destroyForcibly();
        }
    }

    private static File entradaNula() {
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        return new File(windows ? "NUL" : "/dev/null");
    }
}
