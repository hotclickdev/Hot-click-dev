package com.hotclick.service.contenido;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VideoContenidoValidadorTest {

    private static final String MOV_MP4 = "mov,mp4,m4a,3gp,3g2,mj2";
    private static final String WEBM = "matroska,webm";

    @ParameterizedTest
    @DisplayName("formato: mp4, mov y webm pasan, en cualquier mayúscula")
    @ValueSource(strings = {"clip.mp4", "CLIP.MOV", "a.b.c.webm"})
    void formatosPermitidos(String nombre) {
        assertThat(VideoContenidoValidador.extension(nombre)).isIn("mp4", "mov", "webm");
    }

    @ParameterizedTest
    @DisplayName("formato: cualquier otro se rechaza")
    @ValueSource(strings = {"clip.avi", "clip.mkv", "clip.exe", "clip", "clip.mp4.exe", ".mp4x", ""})
    void formatosNoPermitidos(String nombre) {
        assertThatThrownBy(() -> VideoContenidoValidador.extension(nombre))
            .isInstanceOf(IllegalArgumentException.class).hasMessage("El video tiene que ser MP4, MOV o WebM");
    }

    @Test
    @DisplayName("formato: nombre nulo se rechaza")
    void nombreNulo() {
        assertThatThrownBy(() -> VideoContenidoValidador.extension(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("peso: hasta 50 MB pasa; más, vacío o negativo se rechaza")
    void peso() {
        assertThatCode(() -> VideoContenidoValidador.validarTamano(50L * 1024 * 1024)).doesNotThrowAnyException();
        assertThatThrownBy(() -> VideoContenidoValidador.validarTamano(50L * 1024 * 1024 + 1))
            .hasMessage("El video no puede pesar más de 50 MB");
        assertThatThrownBy(() -> VideoContenidoValidador.validarTamano(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VideoContenidoValidador.validarTamano(-5)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("duración: 60 s exactos pasa; 60,1 s se rechaza; 0 se rechaza")
    void duracion() {
        assertThatCode(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 60.0, 1280, 720, 1, 0, "h264"), "mp4"))
            .doesNotThrowAnyException();
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 60.1, 1280, 720, 1, 0, "h264"), "mp4"))
            .hasMessage("El video no puede durar más de 60 segundos");
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 0, 1280, 720, 1, 0, "h264"), "mp4"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("resolución: 1080p horizontal y vertical pasan; 4K o 1440p se rechazan")
    void resolucion() {
        assertThatCode(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 1920, 1080, 1, 0, "h264"), "mp4")).doesNotThrowAnyException();
        assertThatCode(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 1080, 1920, 1, 0, "h264"), "mov")).doesNotThrowAnyException();
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 3840, 2160, 1, 0, "h264"), "mp4"))
            .hasMessage("El video no puede superar la resolución 1080p");
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 2560, 1440, 1, 0, "h264"), "mp4"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 0, 0, 1, 0, "h264"), "mp4"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("contenedor real: el contenido tiene que coincidir con la extensión (no se confía en el nombre)")
    void contenedorReal() {
        assertThatCode(() -> VideoContenidoValidador.validarSonda(new SondaVideo(WEBM, 10, 640, 360, 1, 0, "h264"), "webm")).doesNotThrowAnyException();
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(WEBM, 10, 640, 360, 1, 0, "h264"), "mp4"))
            .hasMessage("El contenido del archivo no coincide con su formato");
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 640, 360, 1, 0, "h264"), "webm"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo("image2", 10, 640, 360, 1, 0, "h264"), "mp4"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("sin flujo de video (solo audio) o sonda nula se rechaza")
    void sinVideo() {
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 0, 0, 0, 0, ""), "mp4"))
            .hasMessage("El archivo no es un video válido");
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(null, "mp4")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("fotogramas: uno cada 4 s (máximo 15) más 2 al azar, sin pasarse del final")
    void momentos() {
        double[] m = VideoContenidoValidador.momentosDeFotogramas(60.0, new java.util.Random(1));
        assertThat(m).hasSize(17); // 15 regulares + 2 al azar
        for (int i = 0; i < 15; i++) assertThat(m[i]).isEqualTo(Math.min(i * 4.0, 59.9));
        assertThat(VideoContenidoValidador.momentosDeFotogramas(30.0, new java.util.Random(1))).hasSize(10); // 8 + 2
        double[] corto = VideoContenidoValidador.momentosDeFotogramas(0.5, new java.util.Random(1));
        assertThat(corto).hasSize(3);
        for (double t : corto) assertThat(t).isBetween(0.0, 0.4);
    }

    @Test
    @DisplayName("los 2 fotogramas al azar cambian de una subida a otra (no se puede esconder nada entre dos muestras fijas)")
    void momentosAlAzar() {
        var azar = new java.security.SecureRandom();
        double[] a = VideoContenidoValidador.momentosDeFotogramas(60.0, azar);
        double[] b = VideoContenidoValidador.momentosDeFotogramas(60.0, azar);
        assertThat(a[15]).isNotEqualTo(b[15]);
        assertThat(VideoContenidoValidador.indicePoster(a.length)).isEqualTo(7);
    }

    @Test
    @DisplayName("más de una pista de video, pistas de datos o subtítulos y códecs fuera de la lista se rechazan")
    void pistasYCodec() {
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 640, 360, 2, 0, "h264"), "mp4"))
            .hasMessage("El video tiene que tener una sola pista de video");
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 640, 360, 1, 1, "h264"), "mp4"))
            .hasMessage("El video no puede traer pistas de datos, subtítulos o adjuntos");
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 640, 360, 1, 0, "prores"), "mov"))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("H.264");
        for (String ok : new String[] {"h264", "hevc", "vp8", "vp9", "av1"}) {
            String ext = ok.startsWith("vp") ? "webm" : "mp4";
            String formato = "webm".equals(ext) ? WEBM : MOV_MP4;
            assertThatCode(() -> VideoContenidoValidador.validarSonda(new SondaVideo(formato, 10, 640, 360, 1, 0, ok), ext))
                .doesNotThrowAnyException();
        }
    }

    @Test
    @DisplayName("content-type por extensión")
    void contentType() {
        assertThat(VideoContenidoValidador.contentType("mp4")).isEqualTo("video/mp4");
        assertThat(VideoContenidoValidador.contentType("mov")).isEqualTo("video/quicktime");
        assertThat(VideoContenidoValidador.contentType("webm")).isEqualTo("video/webm");
    }
}
