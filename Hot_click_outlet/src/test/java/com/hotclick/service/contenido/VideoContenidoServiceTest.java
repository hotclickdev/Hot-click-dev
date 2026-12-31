package com.hotclick.service.contenido;

import com.hotclick.exception.PlanLimitException;
import com.hotclick.model.Contenido;
import com.hotclick.model.ContenidoSubida;
import com.hotclick.model.ImagenModerada;
import com.hotclick.repository.ContenidoRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.service.ImageModerationService;
import com.hotclick.service.moderacion.AnalizadorImagen;
import com.hotclick.service.moderacion.PoliticaModeracionImagen;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Flujo de la subida de video con ffmpeg, el almacenamiento y la tabla de subidas reemplazados por dobles. */
class VideoContenidoServiceTest {

    /** ffmpeg de mentira: devuelve la sonda y los fotogramas que se le configuren y recuerda qué archivo le llegó. */
    static class FfmpegFalso implements VideoHerramientas {
        boolean disponible = true;
        SondaVideo sonda = new SondaVideo("mov,mp4,m4a,3gp,3g2,mj2", 30.0, 1280, 720, 1, 0, "h264");
        boolean fallaElFotograma = false;
        final List<Double> momentos = new ArrayList<>();
        Path archivoVisto;

        @Override public boolean disponible() { return disponible; }

        @Override
        public SondaVideo sondear(Path archivo) {
            archivoVisto = archivo;
            return sonda;
        }

        @Override
        public byte[] fotograma(Path archivo, double segundo) throws IOException {
            if (fallaElFotograma) throw new IOException("ffmpeg falló");
            momentos.add(segundo);
            return new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) momentos.size()};
        }
    }

    /** Almacenamiento en memoria: recuerda qué se guardó y si fue público o privado. */
    static class AlmacenFalso implements AlmacenVideoContenido {
        final Map<String, Boolean> guardados = new HashMap<>();
        byte[] posterGuardado;
        boolean separado = true;
        boolean fallaAlGuardar = false;

        @Override public boolean bucketPrivadoSeparado() { return separado; }

        @Override
        public void guardar(Path video, String clave, String contentType, byte[] posterJpeg, boolean publico) throws IOException {
            if (fallaAlGuardar) throw new IOException("bucket caído");
            assertThat(video).exists(); // el temporal todavía existe mientras se guarda
            guardados.put(clave, publico);
            posterGuardado = posterJpeg;
        }

        @Override public void publicar(String clave, String contentType) { guardados.put(clave, true); }
        @Override public void eliminar(String clave) { guardados.remove(clave); }
        @Override public String urlPublica(String clave) { return "https://cdn.test/" + clave; }
        @Override public String urlFirmada(String clave, java.time.Duration duracion) { return null; }
    }

    /** Tabla de subidas en memoria (sin base de datos). */
    static class SubidasFalsas extends ContenidoSubidaService {
        final Map<String, String> filas = new HashMap<>();
        long videosContados = 0;
        int cupoVisto = -1;

        SubidasFalsas() { super(null, null); }

        @Override public long contarVideos(Long empresaId) { return videosContados; }

        @Override
        public void registrarVideo(Long empresaId, String clave, String veredicto, String sha256, int cupo) {
            assertThat(sha256).hasSize(64);
            cupoVisto = cupo;
            filas.put(clave, veredicto);
        }

        @Override
        public void registrarVideoRechazado(Long empresaId, String clave, String sha256) {
            filas.put(clave, ContenidoSubida.RECHAZADA);
        }

        @Override public void eliminar(String clave) { filas.remove(clave); }

        boolean yaRechazado = false;

        @Override public boolean videoRechazado(Long empresaId, String sha256) { return yaRechazado; }
    }

    private FfmpegFalso ffmpeg;
    private AlmacenFalso almacen;
    private SubidasFalsas subidas;
    private ImageModerationService moderacion;
    private ContenidoRepository repo;
    private EmpresaRepository empresas;
    private VideoContenidoService service;

    private static AnalizadorImagen.Veredicto veredicto(String estado, String motivo) {
        return new AnalizadorImagen.Veredicto(estado, motivo, "{}", 1);
    }

    private static MockMultipartFile archivo(String nombre) {
        return new MockMultipartFile("file", nombre, "video/mp4", new byte[] {0, 0, 0, 24, 'f', 't', 'y', 'p'});
    }

    @BeforeEach
    void preparar() {
        ffmpeg = new FfmpegFalso();
        almacen = new AlmacenFalso();
        subidas = new SubidasFalsas();
        moderacion = mock(ImageModerationService.class);
        repo = mock(ContenidoRepository.class);
        empresas = mock(EmpresaRepository.class);
        when(empresas.findNombrePlanEfectivo(7L)).thenReturn(Optional.of("EMPRENDEDOR"));
        when(repo.existsByEmpresaIdAndEstado(7L, Contenido.PUBLICADO)).thenReturn(true); // tienda con contenido publicado
        when(moderacion.analizarFotogramas(anyList(), anyBoolean()))
            .thenReturn(veredicto(ImagenModerada.APROBADA, null));
        service = new VideoContenidoService(ffmpeg, almacen, moderacion, repo, empresas, subidas,
            new DirectorioTemporal(System.getProperty("java.io.tmpdir")));
    }

    @Test
    @DisplayName("ffmpeg no disponible → VideoNoDisponibleException (503) y no se toca nada")
    void sinFfmpeg() {
        ffmpeg.disponible = false;
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false)).isInstanceOf(VideoNoDisponibleException.class);
        assertThat(almacen.guardados).isEmpty();
    }

    @Test
    @DisplayName("A1: si el bucket privado es el mismo que el público → 503 VIDEO_NO_DISPONIBLE y no se procesa ni se guarda nada")
    void sinBucketPrivadoSeparado() {
        almacen.separado = false;
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false)).isInstanceOf(VideoNoDisponibleException.class);
        assertThat(almacen.guardados).isEmpty();
        assertThat(subidas.filas).isEmpty();
        assertThat(ffmpeg.archivoVisto).isNull();
    }

    @Test
    @DisplayName("un video ya rechazado no se puede volver a subir: no se procesa ni se guarda")
    void videoYaRechazado() {
        subidas.yaRechazado = true;
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false)).isInstanceOf(ContenidoRechazoException.class);
        assertThat(almacen.guardados).isEmpty();
        assertThat(ffmpeg.archivoVisto).isNull();
    }

    @Test
    @DisplayName("video aprobado de una tienda con contenido publicado: 1 fotograma cada 4 s + 2 al azar, público, registrado APROBADA")
    void aprobado() throws IOException {
        var r = service.subir(archivo("a.mp4"), 7L, false);
        assertThat(r.enRevision()).isFalse();
        // 30 s → 8 regulares (0, 4, ..., 28) y 2 al azar.
        assertThat(ffmpeg.momentos).hasSize(10);
        assertThat(ffmpeg.momentos.subList(0, 8)).containsExactly(0.0, 4.0, 8.0, 12.0, 16.0, 20.0, 24.0, 28.0);
        assertThat(ffmpeg.momentos.subList(8, 10)).allMatch(t -> t >= 0 && t <= 29.9);
        assertThat(r.videoClave()).matches("contenido/videos/7/[0-9a-f-]{36}\\.mp4");
        assertThat(almacen.guardados.get(r.videoClave())).isTrue();
        assertThat(subidas.filas.get(r.videoClave())).isEqualTo(ContenidoSubida.APROBADA);
        assertThat(subidas.cupoVisto).isEqualTo(3);
        assertThat(r.videoUrl()).startsWith("https://cdn.test/contenido/videos/7/");
        assertThat(r.posterUrl()).endsWith(".jpg");
        assertThat(almacen.posterGuardado).containsExactly((byte) 0xFF, (byte) 0xD8, (byte) 5); // el 5.º de 10 (índice 4): el regular del medio
        verify(moderacion).analizarFotogramas(anyList(), anyBoolean()); // todos los fotogramas juntos
        assertThat(ffmpeg.archivoVisto).doesNotExist(); // el temporal se borró
    }

    @Test
    @DisplayName("un video de 60 s saca 17 fotogramas (15 regulares + 2 al azar)")
    void sesentaSegundos() throws IOException {
        ffmpeg.sonda = new SondaVideo("mov,mp4,m4a,3gp,3g2,mj2", 60.0, 1280, 720, 1, 0, "h264");
        service.subir(archivo("a.mp4"), 7L, false);
        assertThat(ffmpeg.momentos).hasSize(17);
    }

    @Test
    @DisplayName("A2: el primer video de una tienda sin contenido publicado va a revisión aunque pase el filtro")
    void primerVideoVaARevision() throws IOException {
        when(repo.existsByEmpresaIdAndEstado(7L, Contenido.PUBLICADO)).thenReturn(false);
        var r = service.subir(archivo("a.mp4"), 7L, false);
        assertThat(r.enRevision()).isTrue();
        assertThat(r.videoUrl()).isNull();
        assertThat(r.posterUrl()).isNull();
        assertThat(almacen.guardados.get(r.videoClave())).isFalse(); // bucket privado
        assertThat(subidas.filas.get(r.videoClave())).isEqualTo(ContenidoSubida.EN_REVISION);
    }

    @Test
    @DisplayName("video con texto en un fotograma (revisión): privado, sin URLs públicas, EN_REVISION y avisa el motivo")
    void enRevision() throws IOException {
        when(moderacion.analizarFotogramas(anyList(), anyBoolean()))
            .thenReturn(veredicto(ImagenModerada.PENDIENTE_REVISION, PoliticaModeracionImagen.MOTIVO_TEXTO_VIDEO));
        ffmpeg.sonda = new SondaVideo("matroska,webm", 30.0, 1280, 720, 1, 0, "vp9");
        var r = service.subir(archivo("a.webm"), 7L, false);
        assertThat(r.enRevision()).isTrue();
        assertThat(r.videoUrl()).isNull();
        assertThat(r.posterUrl()).isNull();
        assertThat(r.motivo()).isEqualTo(PoliticaModeracionImagen.MOTIVO_TEXTO_VIDEO);
        assertThat(almacen.guardados.get(r.videoClave())).isFalse();
        assertThat(subidas.filas.get(r.videoClave())).isEqualTo(ContenidoSubida.EN_REVISION);
        assertThat(r.videoClave()).endsWith(".webm");
    }

    @Test
    @DisplayName("video rechazado por el filtro: ContenidoRechazoException, no se guarda el archivo y queda constancia RECHAZADA")
    void rechazado() {
        when(moderacion.analizarFotogramas(anyList(), anyBoolean()))
            .thenReturn(veredicto(ImagenModerada.RECHAZADA, PoliticaModeracionImagen.MOTIVO_MENORES_CONTENIDO));
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false))
            .isInstanceOf(ContenidoRechazoException.class)
            .satisfies(e -> assertThat(((ContenidoRechazoException) e).getCodigo()).isEqualTo("MENORES"));
        assertThat(almacen.guardados).isEmpty();
        assertThat(subidas.filas.values()).containsExactly(ContenidoSubida.RECHAZADA);
        assertThat(ffmpeg.archivoVisto).doesNotExist();
    }

    @Test
    @DisplayName("video de más de 60 s: se rechaza antes de sacar fotogramas y el temporal se borra")
    void demasiadoLargo() {
        ffmpeg.sonda = new SondaVideo("mov,mp4,m4a,3gp,3g2,mj2", 61.0, 1280, 720, 1, 0, "h264");
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false))
            .isInstanceOf(IllegalArgumentException.class).hasMessage("El video no puede durar más de 60 segundos");
        assertThat(ffmpeg.momentos).isEmpty();
        assertThat(almacen.guardados).isEmpty();
        assertThat(ffmpeg.archivoVisto).doesNotExist();
    }

    @Test
    @DisplayName("A2: dos pistas de video, pista de datos o subtítulos, o códec raro: se rechaza antes de sacar fotogramas")
    void pistasYCodec() {
        ffmpeg.sonda = new SondaVideo("mov,mp4,m4a,3gp,3g2,mj2", 30.0, 1280, 720, 2, 0, "h264");
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false)).isInstanceOf(IllegalArgumentException.class);
        ffmpeg.sonda = new SondaVideo("mov,mp4,m4a,3gp,3g2,mj2", 30.0, 1280, 720, 1, 1, "h264");
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false)).isInstanceOf(IllegalArgumentException.class);
        ffmpeg.sonda = new SondaVideo("mov,mp4,m4a,3gp,3g2,mj2", 30.0, 1280, 720, 1, 0, "prores");
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false)).isInstanceOf(IllegalArgumentException.class);
        assertThat(ffmpeg.momentos).isEmpty();
        assertThat(subidas.filas).isEmpty();
    }

    @Test
    @DisplayName("formato no permitido (.avi): se rechaza sin llamar a ffmpeg")
    void formato() {
        assertThatThrownBy(() -> service.subir(archivo("a.avi"), 7L, false)).isInstanceOf(IllegalArgumentException.class);
        assertThat(ffmpeg.archivoVisto).isNull();
    }

    @Test
    @DisplayName("si ffmpeg falla al sacar un fotograma: error claro y el temporal se borra")
    void fotogramaFalla() {
        ffmpeg.fallaElFotograma = true;
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("No se pudo revisar el video");
        assertThat(almacen.guardados).isEmpty();
        assertThat(ffmpeg.archivoVisto).doesNotExist();
    }

    @Test
    @DisplayName("si el bucket falla al guardar: se borra la fila de la subida (no queda un video fantasma en el cupo)")
    void bucketFalla() {
        almacen.fallaAlGuardar = true;
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false)).isInstanceOf(IOException.class);
        assertThat(subidas.filas).isEmpty();
        assertThat(ffmpeg.archivoVisto).doesNotExist();
    }

    @Test
    @DisplayName("A3: el cupo cuenta las subidas registradas (Emprendedor 3): PlanLimitException antes de procesar nada")
    void cupoLleno() {
        subidas.videosContados = 3;
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false)).isInstanceOf(PlanLimitException.class);
        assertThat(ffmpeg.archivoVisto).isNull();
    }

    @Test
    @DisplayName("el cupo de PYME es 15: con 14 videos todavía deja subir")
    void cupoPyme() throws IOException {
        when(empresas.findNombrePlanEfectivo(7L)).thenReturn(Optional.of("PYME"));
        subidas.videosContados = 14;
        assertThat(service.subir(archivo("a.mp4"), 7L, false).enRevision()).isFalse();
        assertThat(subidas.cupoVisto).isEqualTo(15);
        subidas.videosContados = 15;
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false)).isInstanceOf(PlanLimitException.class);
    }

    @Test
    @DisplayName("archivo vacío → error claro")
    void vacio() {
        var vacio = new MockMultipartFile("file", "a.mp4", "video/mp4", new byte[0]);
        assertThatThrownBy(() -> service.subir(vacio, 7L, false)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("el temporal se crea con la extensión real y ffmpeg lo recibe (el demuxer se fuerza por extensión)")
    void temporalConExtension() throws IOException {
        service.subir(archivo("clip.mov"), 7L, false);
        assertThat(ffmpeg.archivoVisto.getFileName().toString()).endsWith(".mov");
        assertThat(Files.exists(ffmpeg.archivoVisto)).isFalse();
    }
}
