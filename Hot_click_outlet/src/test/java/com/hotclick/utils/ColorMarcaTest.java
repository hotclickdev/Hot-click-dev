package com.hotclick.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("[NEGOCIO] Color de marca: solo #RRGGBB")
class ColorMarcaTest {

    @ParameterizedTest
    @ValueSource(strings = {"#1747A8", "#1747a8", "#000000", "#FfFfFf"})
    void valido(String c) {
        assertThatCode(() -> ColorMarca.verificar(c)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @NullAndEmptySource
    void vacioONuloSeAcepta(String c) {
        assertThatCode(() -> ColorMarca.verificar(c)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"red", "#12", "#GGGGGG", "#1747A8;x", "javascript:", " #1747A8", "#1747A8 ", "   ", "1747A8", "#1747A8\n", "#1747A81"})
    void rechazado(String c) {
        assertThatThrownBy(() -> ColorMarca.verificar(c))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(ColorMarca.MENSAJE);
    }
}
