package com.hotclick.service.contenido;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * ffprobe y ffmpeg con {@link ProcessBuilder}: sin shell (cada argumento va por separado), con tope de tiempo,
 * sin leer de la entrada estándar y con solo el protocolo {@code file} (un archivo que en realidad sea una lista de
 * reproducción o un {@code concat} no puede leer otros archivos ni salir a la red). El demuxer se fuerza según la
 * extensión del archivo temporal (mp4/mov o webm), con lista blanca de formatos y de códecs, sin audio, subtítulos ni
 * datos y con un solo hilo. A lo sumo 3 procesos a la vez en todo el servidor: si no hay lugar en unos segundos, 503.
 * Los archivos temporales los crea y borra quien llama.
 */
@Component
public class FfmpegVideoHerramientas implements VideoHerramientas {

    private static final Logger log = LoggerFactory.getLogger(FfmpegVideoHerramientas.class);
    private static final int MAX_BYTES_SALIDA = 5 * 1024 * 1024;
    /** Lado mayor del fotograma que sale: AnalizadorImagen lo reduce igual a 768 px. */
    private static final String FILTRO_ESCALA = "scale=w=768:h=768:force_original_aspect_ratio=decrease";

    /** Códecs que ffmpeg puede abrir: los de video aceptados y los de audio habituales (el audio no se decodifica ni se analiza). */
    private static final String CODECS_PERMITIDOS = "h264,hevc,vp8,vp9,av1,aac,opus,vorbis,mp3";
    static final int PROCESOS_SIMULTANEOS = 3;
    static final long ESPERA_PERMISO_SEGUNDOS = 8;

    /** Tope global de procesos ffmpeg/ffprobe a la vez (cada uno puede usar mucha CPU y memoria). */
    Semaphore permisos = new Semaphore(PROCESOS_SIMULTANEOS);
    long esperaPermisoSegundos = ESPERA_PERMISO_SEGUNDOS;

    private final ObjectMapper mapper = new ObjectMapper();
    private final DirectorioTemporal temporales;

    public FfmpegVideoHerramientas(DirectorioTemporal temporales) {
        this.temporales = temporales;
    }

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
        byte[] salida = ejecutar(comandoSonda(archivo), MAX_BYTES_SALIDA, timeoutSegundos);
        try {
            return interpretar(mapper.readTree(salida));
        } catch (IOException e) {
            throw new IOException("ffprobe devolvió algo ilegible");
        }
    }

    /** El comando de ffprobe (visible para las pruebas): sin shell, solo el protocolo file y las listas blancas. */
    List<String> comandoSonda(Path archivo) {
        List<String> cmd = new ArrayList<>(List.of(ffprobe, "-v", "error", "-protocol_whitelist", "file"));
        cmd.addAll(listasBlancas(archivo));
        cmd.addAll(demuxer(archivo));
        cmd.addAll(List.of("-print_format", "json", "-show_entries",
            "format=format_name,duration:stream=codec_type,codec_name,width,height,duration", "-i", archivo.toString()));
        return cmd;
    }

    /**
     * Lee la sonda. Alto, ancho, códec y duración salen de la primera pista de video (la que ffmpeg muestrea); la
     * duración es la mayor entre la de esa pista y la del contenedor.
     */
    static SondaVideo interpretar(JsonNode raiz) {
        String formato = raiz.path("format").path("format_name").asText("");
        double duracion = leerDuracion(raiz.path("format").path("duration"));
        int ancho = 0;
        int alto = 0;
        int pistasVideo = 0;
        int noPermitidas = 0;
        String codec = "";
        for (JsonNode flujo : raiz.path("streams")) {
            String tipo = flujo.path("codec_type").asText("");
            if ("video".equals(tipo)) {
                if (pistasVideo == 0) {
                    ancho = flujo.path("width").asInt(0);
                    alto = flujo.path("height").asInt(0);
                    codec = flujo.path("codec_name").asText("");
                    duracion = Math.max(duracion, leerDuracion(flujo.path("duration")));
                }
                pistasVideo++;
            } else if (!"audio".equals(tipo)) {
                noPermitidas++;
            }
        }
        return new SondaVideo(formato, duracion, ancho, alto, pistasVideo, noPermitidas, codec);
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
        byte[] jpeg = ejecutar(comandoFotograma(archivo, segundo), MAX_BYTES_SALIDA, timeoutSegundos);
        if (jpeg.length == 0) throw new IOException("ffmpeg no devolvió ningún fotograma");
        return jpeg;
    }

    /** El comando de ffmpeg (visible para las pruebas): solo la primera pista de video, sin audio, subtítulos ni datos, un hilo. */
    List<String> comandoFotograma(Path archivo, double segundo) {
        List<String> cmd = new ArrayList<>(List.of(ffmpeg, "-v", "error", "-nostdin", "-protocol_whitelist", "file"));
        cmd.addAll(List.of("-ss", String.format(Locale.ROOT, "%.3f", Math.max(0, segundo))));
        cmd.addAll(listasBlancas(archivo));
        cmd.addAll(demuxer(archivo));
        cmd.addAll(List.of("-i", archivo.toString(), "-map", "0:v:0", "-an", "-sn", "-dn", "-threads", "1",
            "-frames:v", "1", "-vf", FILTRO_ESCALA,
            "-f", "image2pipe", "-c:v", "mjpeg", "-q:v", "4", "pipe:1"));
        return cmd;
    }

    /** Solo los formatos del contenedor y los códecs permitidos pueden abrirse. */
    private static List<String> listasBlancas(Path archivo) {
        String formatos = archivo.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".webm") ? "matroska,webm" : "mov,mp4";
        return List.of("-format_whitelist", formatos, "-codec_whitelist", CODECS_PERMITIDOS);
    }

    /** Fuerza el demuxer según la extensión (mp4/mov = mov, webm = matroska): nada de adivinar el formato. */
    private static List<String> demuxer(Path archivo) {
        String nombre = archivo.getFileName().toString().toLowerCase(Locale.ROOT);
        if (nombre.endsWith(".webm")) return List.of("-f", "matroska");
        return List.of("-f", "mov");
    }

    /**
     * Corre el comando sin shell. La salida estándar va a un archivo temporal (sin hilos auxiliares, así el
     * proceso nunca se bloquea por una tubería llena); se lee con tope y se borra siempre. La de errores se
     * descarta. Pasado el tiempo se mata el proceso.
     */
    private byte[] ejecutar(List<String> cmd, int maxBytes, long timeoutSegundos) throws IOException {
        boolean permiso = adquirirPermiso();
        Path salida = null;
        Process proceso = null;
        try {
            salida = temporales.crear("hc-ffmpeg-out-", ".bin");
            proceso = new ProcessBuilder(cmd)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .redirectInput(ProcessBuilder.Redirect.from(entradaNula()))
                .redirectOutput(salida.toFile())
                .start();
            if (!proceso.waitFor(timeoutSegundos, TimeUnit.SECONDS)) {
                throw new IOException("El procesamiento del video tardó demasiado");
            }
            if (proceso.exitValue() != 0) throw new IOException("ffmpeg no pudo leer el archivo");
            if (Files.size(salida) > maxBytes) throw new IOException("La salida de ffmpeg es demasiado grande");
            return Files.readAllBytes(salida);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Procesamiento interrumpido");
        } finally {
            if (proceso != null) proceso.destroyForcibly();
            if (salida != null) Files.deleteIfExists(salida);
            if (permiso) permisos.release();
        }
    }

    /** Espera un lugar entre los procesos simultáneos; si no hay en unos segundos, la subida responde 503. */
    private boolean adquirirPermiso() {
        try {
            if (!permisos.tryAcquire(esperaPermisoSegundos, TimeUnit.SECONDS)) throw new VideoNoDisponibleException();
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VideoNoDisponibleException();
        }
    }

    private static File entradaNula() {
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        return new File(windows ? "NUL" : "/dev/null");
    }
}
