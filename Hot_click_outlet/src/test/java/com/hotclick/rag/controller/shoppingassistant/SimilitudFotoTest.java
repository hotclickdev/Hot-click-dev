package com.hotclick.rag.controller.shoppingassistant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Búsqueda por foto: «Muy parecido» solo con coincidencia real de nombre")
class SimilitudFotoTest {

    private static final int UMBRAL_MUY_PARECIDO = 80;

    @Test
    @DisplayName("Los casos de QA (taza → café, taladro → batería) ya no salen como muy parecidos, ni en primer lugar")
    void casosDeQa() {
        assertThat(SimilitudFoto.puntaje(List.of("Mug", "Coffee cup"), "Caja de drip coffee", 0)).isLessThan(UMBRAL_MUY_PARECIDO);
        assertThat(SimilitudFoto.puntaje(List.of("Hammer drill"), "Power bank", 0)).isLessThan(UMBRAL_MUY_PARECIDO);
    }

    @Test
    @DisplayName("La etiqueta completa dentro del nombre sí es muy parecido, sin importar tildes ni posición")
    void etiquetaCompleta() {
        assertThat(SimilitudFoto.puntaje(List.of("Sillón verde"), "SILLON de sala verde", 4)).isEqualTo(SimilitudFoto.ALTA);
    }

    @Test
    @DisplayName("Una sola palabra o una coincidencia parcial no alcanzan")
    void parcialNoAlcanza() {
        assertThat(SimilitudFoto.puntaje(List.of("Taza"), "Taza de cerámica", 0)).isLessThan(UMBRAL_MUY_PARECIDO);
        assertThat(SimilitudFoto.puntaje(List.of("Sillón verde"), "Sillón rojo", 0)).isLessThan(UMBRAL_MUY_PARECIDO);
        assertThat(SimilitudFoto.puntaje(List.of("la de"), "Mesa", 0)).isLessThan(UMBRAL_MUY_PARECIDO);
    }

    @Test
    @DisplayName("Sin nombre o sin etiquetas no falla y el puntaje baja con la posición")
    void bordes() {
        assertThat(SimilitudFoto.puntaje(List.of("Sillón verde"), null, 0)).isEqualTo(74);
        assertThat(SimilitudFoto.puntaje(List.of(), "Mesa", 1)).isEqualTo(70);
        assertThat(SimilitudFoto.puntaje(List.of(), "Mesa", 50)).isEqualTo(50);
    }
}
