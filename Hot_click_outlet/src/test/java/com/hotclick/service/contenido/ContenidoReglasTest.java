package com.hotclick.service.contenido;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ContenidoReglasTest {

    @Test
    @DisplayName("cupo de videos por plan: Emprendedor 3, PYME 15, Negocio Plus 40; desconocido = Emprendedor")
    void cupos() {
        assertThat(ContenidoReglas.cupoVideos("EMPRENDEDOR")).isEqualTo(3);
        assertThat(ContenidoReglas.cupoVideos("PYME")).isEqualTo(15);
        assertThat(ContenidoReglas.cupoVideos(" pyme ")).isEqualTo(15);
        assertThat(ContenidoReglas.cupoVideos("NEGOCIO_PLUS")).isEqualTo(40);
        assertThat(ContenidoReglas.cupoVideos("GRATUITO")).isEqualTo(3);
        assertThat(ContenidoReglas.cupoVideos(null)).isEqualTo(3);
    }

    @ParameterizedTest
    @DisplayName("negocio de moda según su categoría (sin tildes ni mayúsculas)")
    @ValueSource(strings = {"Ropa", "Moda y accesorios", "LENCERÍA", "Calzado", "Boutique", "Joyería"})
    void moda(String categoria) {
        assertThat(ContenidoReglas.esNegocioDeModa(categoria)).isTrue();
    }

    @ParameterizedTest
    @DisplayName("el resto de los rubros no es moda")
    @ValueSource(strings = {"Tecnología", "Hogar", "Panadería", "Café", "", "   "})
    void noModa(String categoria) {
        assertThat(ContenidoReglas.esNegocioDeModa(categoria)).isFalse();
        assertThat(ContenidoReglas.esNegocioDeModa(null)).isFalse();
    }

    @Test
    @DisplayName("la clave de video tiene que ser del negocio y con formato exacto (nada de ../ ni de otro negocio)")
    void claveDeVideo() {
        String ok = "contenido/videos/7/" + UUID.randomUUID() + ".mp4";
        assertThat(ContenidoReglas.claveVideoValida(ok, 7L)).isTrue();
        assertThat(ContenidoReglas.claveVideoValida(ok, 8L)).isFalse();
        assertThat(ContenidoReglas.claveVideoValida("contenido/videos/7/../8/" + UUID.randomUUID() + ".mp4", 7L)).isFalse();
        assertThat(ContenidoReglas.claveVideoValida("contenido/videos/7/" + UUID.randomUUID() + ".exe", 7L)).isFalse();
        assertThat(ContenidoReglas.claveVideoValida("contenido/videos/70/" + UUID.randomUUID() + ".mp4", 7L)).isFalse();
        assertThat(ContenidoReglas.claveVideoValida(null, 7L)).isFalse();
        assertThat(ContenidoReglas.claveVideoValida(ok, null)).isFalse();
    }

    @Test
    @DisplayName("la clave del póster comparte nombre con el video y termina en .jpg")
    void poster() {
        assertThat(AlmacenVideoContenido.clavePoster("contenido/videos/7/abc.mp4")).isEqualTo("contenido/videos/7/abc.jpg");
        assertThat(AlmacenVideoContenido.clavePoster("contenido/videos/7/abc")).isEqualTo("contenido/videos/7/abc.jpg");
    }
}
