package com.hotclick.service.contenido;

import com.hotclick.exception.PlanLimitException;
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

/** Flujo de la subida de video con ffmpeg y el almacenamiento reemplazados por dobles: no hace falta ningún binario. */
class VideoContenidoServiceTest {

    /** ffmpeg de mentira: devuelve la sonda y los fotogramas que se le configuren y recuerda qué archivo le llegó. */
    static class FfmpegFalso implements VideoHerramientas {
        boolean disponible = true;
        SondaVideo sonda = new SondaVideo("mov,mp4,m4a,3gp,3g2,mj2", 30.0, 1280, 720, true);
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

        @Override
        public void guardar(Path video, String clave, String contentType, byte[] posterJpeg, boolean publico) {
            assertThat(video).exists(); // el temporal todavía existe mientras se guarda
            guardados.put(clave, publico);
            posterGuardado = posterJpeg;
        }

        @Override public Estado estado(String clave) {
            Boolean p = guardados.get(clave);
            return p == null ? Estado.NO_EXISTE : p ? Estado.PUBLICO : Estado.PRIVADO;
        }
        @Override public void publicar(String clave, String contentType) { guardados.put(clave, true); }
        @Override public void eliminar(String clave) { guardados.remove(clave); }
        @Override public String urlPublica(String clave) { return "https://cdn.test/" + clave; }
        @Override public String urlFirmada(String clave, java.time.Duration duracion) { return null; }
    }

    private FfmpegFalso ffmpeg;
    private AlmacenFalso almacen;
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
        moderacion = mock(ImageModerationService.class);
        repo = mock(ContenidoRepository.class);
        empresas = mock(EmpresaRepository.class);
        when(empresas.findNombrePlanEfectivo(7L)).thenReturn(Optional.of("EMPRENDEDOR"));
        when(repo.contarVideosActivos(7L, null)).thenReturn(0L);
        when(moderacion.analizarFotogramas(anyList(), anyBoolean()))
            .thenReturn(veredicto(ImagenModerada.APROBADA, null));
        service = new VideoContenidoService(ffmpeg, almacen, moderacion, repo, empresas);
    }

    @Test
    @DisplayName("ffmpeg no disponible → VideoNoDisponibleException (503) y no se toca nada")
    void sinFfmpeg() {
        ffmpeg.disponible = false;
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false)).isInstanceOf(VideoNoDisponibleException.class);
        assertThat(almacen.guardados).isEmpty();
    }

    @Test
    @DisplayName("video aprobado: 3 fotogramas al 10/50/90 %, guardado público con clave del negocio y póster del fotograma central")
    void aprobado() throws IOException {
        var r = service.subir(archivo("a.mp4"), 7L, false);
        assertThat(r.enRevision()).isFalse();
        assertThat(ffmpeg.momentos).containsExactly(3.0, 15.0, 27.0);
        assertThat(r.videoClave()).matches("contenido/videos/7/[0-9a-f-]{36}\\.mp4");
        assertThat(almacen.guardados.get(r.videoClave())).isTrue();
        assertThat(r.videoUrl()).startsWith("https://cdn.test/contenido/videos/7/");
        assertThat(r.posterUrl()).endsWith(".jpg");
        assertThat(almacen.posterGuardado).containsExactly((byte) 0xFF, (byte) 0xD8, (byte) 2); // el 2.º, el central
        // Se analizaron los 3 fotogramas juntos.
        verify(moderacion).analizarFotogramas(anyList(), anyBoolean());
        // El temporal se borró.
        assertThat(ffmpeg.archivoVisto).doesNotExist();
    }

    @Test
    @DisplayName("video con texto en un fotograma (revisión): se guarda en privado, sin URLs públicas, y avisa el motivo")
    void enRevision() throws IOException {
        when(moderacion.analizarFotogramas(anyList(), anyBoolean()))
            .thenReturn(veredicto(ImagenModerada.PENDIENTE_REVISION, PoliticaModeracionImagen.MOTIVO_TEXTO_VIDEO));
        ffmpeg.sonda = new SondaVideo("matroska,webm", 30.0, 1280, 720, true);
        var r = service.subir(archivo("a.webm"), 7L, false);
        assertThat(r.enRevision()).isTrue();
        assertThat(r.videoUrl()).isNull();
        assertThat(r.posterUrl()).isNull();
        assertThat(r.motivo()).isEqualTo(PoliticaModeracionImagen.MOTIVO_TEXTO_VIDEO);
        assertThat(almacen.guardados.get(r.videoClave())).isFalse();
        assertThat(r.videoClave()).endsWith(".webm");
    }

    @Test
    @DisplayName("video rechazado por el filtro: ContenidoRechazoException y no se guarda nada")
    void rechazado() {
        when(moderacion.analizarFotogramas(anyList(), anyBoolean()))
            .thenReturn(veredicto(ImagenModerada.RECHAZADA, PoliticaModeracionImagen.MOTIVO_MENORES_CONTENIDO));
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false))
            .isInstanceOf(ContenidoRechazoException.class)
            .satisfies(e -> assertThat(((ContenidoRechazoException) e).getCodigo()).isEqualTo("MENORES"));
        assertThat(almacen.guardados).isEmpty();
        assertThat(ffmpeg.archivoVisto).doesNotExist();
    }

    @Test
    @DisplayName("video de más de 60 s: se rechaza antes de sacar fotogramas y el temporal se borra")
    void demasiadoLargo() {
        ffmpeg.sonda = new SondaVideo("mov,mp4,m4a,3gp,3g2,mj2", 61.0, 1280, 720, true);
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false))
            .isInstanceOf(IllegalArgumentException.class).hasMessage("El video no puede durar más de 60 segundos");
        assertThat(ffmpeg.momentos).isEmpty();
        assertThat(almacen.guardados).isEmpty();
        assertThat(ffmpeg.archivoVisto).doesNotExist();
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
    @DisplayName("cupo del plan lleno (Emprendedor 3): PlanLimitException antes de procesar nada")
    void cupoLleno() {
        when(repo.contarVideosActivos(7L, null)).thenReturn(3L);
        assertThatThrownBy(() -> service.subir(archivo("a.mp4"), 7L, false)).isInstanceOf(PlanLimitException.class);
        assertThat(ffmpeg.archivoVisto).isNull();
    }

    @Test
    @DisplayName("el cupo de PYME es 15: con 14 videos todavía deja subir")
    void cupoPyme() throws IOException {
        when(empresas.findNombrePlanEfectivo(7L)).thenReturn(Optional.of("PYME"));
        when(repo.contarVideosActivos(7L, null)).thenReturn(14L);
        assertThat(service.subir(archivo("a.mp4"), 7L, false).enRevision()).isFalse();
        when(repo.contarVideosActivos(7L, null)).thenReturn(15L);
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
