package com.hotclick.service.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("ParecidoImagen: la miniatura debe ser una versión reducida de la grande")
class ParecidoImagenTest {

    static BufferedImage degradado(int w, int h, Color a, Color b) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        var g = img.createGraphics();
        g.setPaint(new java.awt.GradientPaint(0, 0, a, w, h, b));
        g.fillRect(0, 0, w, h);
        g.dispose();
        return img;
    }

    @Test
    @DisplayName("la misma imagen a otra escala es parecida")
    void mismaImagen() {
        assertThat(ParecidoImagen.parecidas(degradado(1600, 1200, Color.RED, Color.BLUE),
            degradado(480, 360, Color.RED, Color.BLUE))).isTrue();
    }

    @Test
    @DisplayName("otra imagen (colores distintos) se rechaza")
    void otraImagen() {
        assertThat(ParecidoImagen.parecidas(degradado(1600, 1200, Color.RED, Color.BLUE),
            degradado(480, 360, Color.GREEN, Color.YELLOW))).isFalse();
    }

    @Test
    @DisplayName("otra proporción se rechaza")
    void otraProporcion() {
        assertThat(ParecidoImagen.parecidas(degradado(1600, 1200, Color.RED, Color.BLUE),
            degradado(480, 480, Color.RED, Color.BLUE))).isFalse();
    }

    @Test
    @DisplayName("nulos no son parecidos")
    void nulos() {
        assertThat(ParecidoImagen.parecidas(null, degradado(10, 10, Color.RED, Color.BLUE))).isFalse();
    }
}
