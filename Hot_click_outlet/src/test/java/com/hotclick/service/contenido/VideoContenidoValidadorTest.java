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
        assertThatCode(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 60.0, 1280, 720, true), "mp4"))
            .doesNotThrowAnyException();
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 60.1, 1280, 720, true), "mp4"))
            .hasMessage("El video no puede durar más de 60 segundos");
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 0, 1280, 720, true), "mp4"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("resolución: 1080p horizontal y vertical pasan; 4K o 1440p se rechazan")
    void resolucion() {
        assertThatCode(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 1920, 1080, true), "mp4")).doesNotThrowAnyException();
        assertThatCode(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 1080, 1920, true), "mov")).doesNotThrowAnyException();
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 3840, 2160, true), "mp4"))
            .hasMessage("El video no puede superar la resolución 1080p");
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 2560, 1440, true), "mp4"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 0, 0, true), "mp4"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("contenedor real: el contenido tiene que coincidir con la extensión (no se confía en el nombre)")
    void contenedorReal() {
        assertThatCode(() -> VideoContenidoValidador.validarSonda(new SondaVideo(WEBM, 10, 640, 360, true), "webm")).doesNotThrowAnyException();
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(WEBM, 10, 640, 360, true), "mp4"))
            .hasMessage("El contenido del archivo no coincide con su formato");
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 640, 360, true), "webm"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo("image2", 10, 640, 360, true), "mp4"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("sin flujo de video (solo audio) o sonda nula se rechaza")
    void sinVideo() {
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(new SondaVideo(MOV_MP4, 10, 0, 0, false), "mp4"))
            .hasMessage("El archivo no es un video válido");
        assertThatThrownBy(() -> VideoContenidoValidador.validarSonda(null, "mp4")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("fotogramas al 10, 50 y 90 % de la duración, sin pasarse del final")
    void momentos() {
        double[] m = VideoContenidoValidador.momentosDeFotogramas(60.0);
        assertThat(m).containsExactly(6.0, 30.0, 54.0);
        double[] corto = VideoContenidoValidador.momentosDeFotogramas(0.5);
        for (double t : corto) assertThat(t).isBetween(0.0, 0.4);
    }

    @Test
    @DisplayName("content-type por extensión")
    void contentType() {
        assertThat(VideoContenidoValidador.contentType("mp4")).isEqualTo("video/mp4");
        assertThat(VideoContenidoValidador.contentType("mov")).isEqualTo("video/quicktime");
        assertThat(VideoContenidoValidador.contentType("webm")).isEqualTo("video/webm");
    }
}
