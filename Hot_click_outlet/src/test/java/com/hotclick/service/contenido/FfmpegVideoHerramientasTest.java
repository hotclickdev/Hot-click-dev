package com.hotclick.service.contenido;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class FfmpegVideoHerramientasTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    @DisplayName("sonda: la duración es la mayor entre la pista de video y el contenedor, y ancho/alto/códec son de la primera pista")
    void interpretarDuracionYPista() throws IOException {
        var raiz = JSON.readTree("""
            {"streams":[{"codec_type":"video","codec_name":"h264","width":1280,"height":720,"duration":"90.0"},
                        {"codec_type":"audio","codec_name":"aac","duration":"10.0"}],
             "format":{"format_name":"mov,mp4,m4a,3gp,3g2,mj2","duration":"10.0"}}""");
        SondaVideo s = FfmpegVideoHerramientas.interpretar(raiz);
        assertThat(s.duracionSegundos()).isEqualTo(90.0); // el contenedor dice 10 s, la pista dura 90: manda la mayor
        assertThat(s.pistasVideo()).isEqualTo(1);
        assertThat(s.pistasNoPermitidas()).isZero();
        assertThat(s.codec()).isEqualTo("h264");
        assertThat(s.ancho()).isEqualTo(1280);
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(s, "mp4")).hasMessage("El video no puede durar más de 60 segundos");
    }

    @Test
    @DisplayName("sonda: cuenta las pistas de video extra y las de datos, subtítulos o adjuntos; el audio no cuenta")
    void interpretarPistas() throws IOException {
        var raiz = JSON.readTree("""
            {"streams":[{"codec_type":"video","codec_name":"h264","width":640,"height":360},
                        {"codec_type":"video","codec_name":"mjpeg","width":100,"height":100},
                        {"codec_type":"audio","codec_name":"aac"},
                        {"codec_type":"subtitle","codec_name":"mov_text"},
                        {"codec_type":"data","codec_name":"bin_data"}],
             "format":{"format_name":"mov,mp4,m4a,3gp,3g2,mj2","duration":"5.0"}}""");
        SondaVideo s = FfmpegVideoHerramientas.interpretar(raiz);
        assertThat(s.pistasVideo()).isEqualTo(2);
        assertThat(s.pistasNoPermitidas()).isEqualTo(2);
        assertThat(s.ancho()).isEqualTo(640); // la primera pista, la que ffmpeg muestrea
    }

    @Test
    @DisplayName("M2: los comandos usan lista blanca de formatos y códecs, -map 0:v:0, sin audio/subtítulos/datos y un hilo")
    void comandosEndurecidos() {
        var h = new FfmpegVideoHerramientas(new DirectorioTemporal(System.getProperty("java.io.tmpdir")));
        List<String> frame = h.comandoFotograma(Path.of("x.mp4"), 3.0);
        assertThat(frame).containsSubsequence("-protocol_whitelist", "file");
        assertThat(frame).containsSubsequence("-format_whitelist", "mov,mp4");
        assertThat(frame).containsSubsequence("-codec_whitelist");
        assertThat(frame.get(frame.indexOf("-codec_whitelist") + 1)).contains("h264").contains("av1").doesNotContain("mjpeg");
        assertThat(frame).containsSubsequence("-map", "0:v:0");
        assertThat(frame).contains("-an", "-sn", "-dn");
        assertThat(frame).containsSubsequence("-threads", "1");
        assertThat(frame.indexOf("-codec_whitelist")).isLessThan(frame.indexOf("-i"));

        assertThat(h.comandoFotograma(Path.of("x.webm"), 0).get(h.comandoFotograma(Path.of("x.webm"), 0).indexOf("-format_whitelist") + 1))
            .isEqualTo("matroska,webm");
        List<String> sonda = h.comandoSonda(Path.of("x.mov"));
        assertThat(sonda).containsSubsequence("-format_whitelist", "mov,mp4");
        assertThat(sonda).contains("-codec_whitelist");
        assertThat(sonda).doesNotContain("-an"); // ffprobe no acepta opciones de salida
    }

    @Test
    @DisplayName("A3: con 3 procesos ya corriendo y sin lugar en unos segundos, el cuarto da VideoNoDisponibleException (503)")
    void sinLugarEnElSemaforo() {
        var h = new FfmpegVideoHerramientas(new DirectorioTemporal(System.getProperty("java.io.tmpdir")));
        h.permisos = new Semaphore(0);
        h.esperaPermisoSegundos = 0;
        assertThatThrownBy(() -> h.sondear(Path.of("x.mp4"))).isInstanceOf(VideoNoDisponibleException.class);
        assertThatThrownBy(() -> h.fotograma(Path.of("x.mp4"), 1)).isInstanceOf(VideoNoDisponibleException.class);
        assertThat(FfmpegVideoHerramientas.PROCESOS_SIMULTANEOS).isEqualTo(3);
    }

    @Test
    @DisplayName("A3: el permiso del semáforo se devuelve aunque el proceso falle (no se agota con errores)")
    void permisoSeDevuelve() {
        var h = new FfmpegVideoHerramientas(new DirectorioTemporal(System.getProperty("java.io.tmpdir")));
        h.ffprobe = "binario-que-no-existe-hc";
        h.permisos = new Semaphore(1);
        assertThatThrownBy(() -> h.sondear(Path.of("x.mp4"))).isInstanceOf(IOException.class);
        assertThat(h.permisos.availablePermits()).isEqualTo(1);
    }

    // ── Con ffmpeg real (solo si está en el PATH o en FFMPEG_TEST_DIR; si no, se omiten) ──────────────────────

    private static String binario(String nombre) {
        String dir = System.getenv("FFMPEG_TEST_DIR");
        String candidato = dir == null || dir.isBlank() ? nombre : Path.of(dir, nombre).toString();
        try {
            Process p = new ProcessBuilder(candidato, "-version").redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            return p.waitFor(10, TimeUnit.SECONDS) && p.exitValue() == 0 ? candidato : null;
        } catch (IOException | InterruptedException e) {
            return null;
        }
    }

    private static boolean generar(String ffmpeg, Path salida, String... args) throws IOException, InterruptedException {
        List<String> cmd = new java.util.ArrayList<>(List.of(ffmpeg, "-v", "error", "-y"));
        cmd.addAll(List.of(args));
        cmd.add(salida.toString());
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        p.getInputStream().readAllBytes();
        return p.waitFor(60, TimeUnit.SECONDS) && p.exitValue() == 0 && Files.size(salida) > 0;
    }

    @Test
    @DisplayName("con ffmpeg real: sonda y fotograma de un mp4 H.264 con audio AAC; dos pistas de video se detectan")
    void conFfmpegReal(@TempDir Path tmp) throws Exception {
        String ffmpeg = binario("ffmpeg");
        String ffprobe = binario("ffprobe");
        assumeTrue(ffmpeg != null && ffprobe != null, "ffmpeg/ffprobe no están disponibles: prueba omitida");
        Path uno = tmp.resolve("uno.mp4");
        assumeTrue(generar(ffmpeg, uno, "-f", "lavfi", "-i", "testsrc=duration=6:size=320x240:rate=10",
            "-f", "lavfi", "-i", "sine=duration=6", "-c:v", "libx264", "-c:a", "aac", "-shortest"),
            "este ffmpeg no sabe codificar H.264/AAC: prueba omitida");
        var h = new FfmpegVideoHerramientas(new DirectorioTemporal(System.getProperty("java.io.tmpdir")));
        h.ffmpeg = ffmpeg;
        h.ffprobe = ffprobe;

        SondaVideo s = h.sondear(uno);
        assertThat(s.codec()).isEqualTo("h264");
        assertThat(s.pistasVideo()).isEqualTo(1);
        assertThat(s.pistasNoPermitidas()).isZero();
        assertThat(s.duracionSegundos()).isBetween(5.0, 7.0);
        VideoContenidoValidador.validarSonda(s, "mp4");
        byte[] jpeg = h.fotograma(uno, 3.0);
        assertThat(jpeg).hasSizeGreaterThan(100);
        assertThat(jpeg[0]).isEqualTo((byte) 0xFF);
        assertThat(jpeg[1]).isEqualTo((byte) 0xD8);

        Path dos = tmp.resolve("dos.mp4");
        assumeTrue(generar(ffmpeg, dos, "-f", "lavfi", "-i", "testsrc=duration=4:size=320x240:rate=10",
            "-f", "lavfi", "-i", "testsrc2=duration=4:size=160x120:rate=10", "-map", "0:v", "-map", "1:v", "-c:v", "libx264"),
            "no se pudo generar el archivo de dos pistas: prueba omitida");
        SondaVideo d = h.sondear(dos);
        assertThat(d.pistasVideo()).isEqualTo(2);
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(d, "mp4"))
            .hasMessage("El video tiene que tener una sola pista de video");
    }
}
