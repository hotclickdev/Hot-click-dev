package com.hotclick.rag.controller.shoppingassistant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Búsqueda por foto: la similitud medida manda y la coincidencia real de nombre la sube a «Muy parecido»")
class SimilitudFotoTest {

    /** Similitud medida floja: por sí sola no alcanza para «Muy parecido». */
    private static final int MEDIDA_FLOJA = 67;

    @Test
    @DisplayName("Los casos de QA (taza → café, taladro → batería) no suben a muy parecidos")
    void casosDeQa() {
        assertThat(SimilitudFoto.puntaje(List.of("Mug", "Coffee cup"), "Caja de drip coffee", MEDIDA_FLOJA)).isEqualTo(MEDIDA_FLOJA);
        assertThat(SimilitudFoto.puntaje(List.of("Hammer drill"), "Power bank", MEDIDA_FLOJA)).isEqualTo(MEDIDA_FLOJA);
    }

    @Test
    @DisplayName("La etiqueta completa dentro del nombre sí es muy parecido, sin importar tildes ni si se midió")
    void etiquetaCompleta() {
        assertThat(SimilitudFoto.puntaje(List.of("Sillón verde"), "SILLON de sala verde", MEDIDA_FLOJA)).isEqualTo(SimilitudFoto.ALTA);
        assertThat(SimilitudFoto.puntaje(List.of("Sillón verde"), "SILLON de sala verde", null)).isEqualTo(SimilitudFoto.ALTA);
        assertThat(SimilitudFoto.puntaje(List.of("Sillón verde"), "Sillón verde", 97)).isEqualTo(97);
    }

    @Test
    @DisplayName("Una sola palabra o una coincidencia parcial no alcanzan")
    void parcialNoAlcanza() {
        assertThat(SimilitudFoto.puntaje(List.of("Taza"), "Taza de cerámica", MEDIDA_FLOJA)).isEqualTo(MEDIDA_FLOJA);
        assertThat(SimilitudFoto.puntaje(List.of("Sillón verde"), "Sillón rojo", MEDIDA_FLOJA)).isEqualTo(MEDIDA_FLOJA);
        assertThat(SimilitudFoto.puntaje(List.of("la de"), "Mesa", MEDIDA_FLOJA)).isEqualTo(MEDIDA_FLOJA);
    }

    @Test
    @DisplayName("Sin nombre o sin etiquetas no falla: queda la medida, o null si no se midió")
    void bordes() {
        assertThat(SimilitudFoto.puntaje(List.of("Sillón verde"), null, 74)).isEqualTo(74);
        assertThat(SimilitudFoto.puntaje(List.of(), "Mesa", 85)).isEqualTo(85);
        assertThat(SimilitudFoto.puntaje(List.of(), "Mesa", null)).isNull();
    }
}
