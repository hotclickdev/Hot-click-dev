package com.hotclick.service.publicchat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Chat público: frases cortas, regalos y exclusiones")
class PublicChatIntentFrasesTest {

    private final PublicChatIntentHelper helper = new PublicChatIntentHelper();

    @Test
    @DisplayName("inglés con signos al final y en bordes de mensaje")
    void inglesFrasesCortas() {
        assertThat(helper.isEnglish("How much is it?")).isTrue();
        assertThat(helper.isEnglish("What is the price")).isTrue();
        assertThat(helper.isEnglish("Show me more")).isTrue();
        assertThat(helper.isEnglish("i need")).isTrue();
        assertThat(helper.isEnglish("I'm looking for a gift")).isTrue();
    }

    @Test
    @DisplayName("español sigue siendo español aunque tenga 'a' o una sola palabra inglesa")
    void espanolNoSeConfunde() {
        assertThat(helper.isEnglish("quiero un regalo para mi mamá")).isFalse();
        assertThat(helper.isEnglish("busco algo para la cocina")).isFalse();
        assertThat(helper.isEnglish("lo compro a mi hermano")).isFalse();
        assertThat(helper.isEnglish("un regalo para mi papá")).isFalse();
        assertThat(helper.isEnglish("quiero ver price")).isFalse();
    }

    @Test
    @DisplayName("mensaje nulo o vacío no es inglés")
    void inglesNuloOVacio() {
        assertThat(helper.isEnglish(null)).isFalse();
        assertThat(helper.isEnglish("")).isFalse();
        assertThat(helper.isEnglish("   ")).isFalse();
    }

    @Test
    @DisplayName("gift, present y boda como palabras enteras, con plural")
    void regalosPalabrasEnteras() {
        assertThat(helper.isGiftIntent("a gift for my mom")).isTrue();
        assertThat(helper.isGiftIntent("gifts for my sister")).isTrue();
        assertThat(helper.isGiftIntent("a present for my sister")).isTrue();
        assertThat(helper.isGiftIntent("algo para la boda")).isTrue();
        assertThat(helper.isGiftIntent("bodas")).isTrue();
    }

    @Test
    @DisplayName("presentación no es regalo")
    void presentacionNoEsRegalo() {
        assertThat(helper.isGiftIntent("la presentación del producto")).isFalse();
        assertThat(helper.isGiftIntent("presentacion del producto")).isFalse();
        assertThat(helper.isGiftIntent("quiero ver la presentación")).isFalse();
    }

    @Test
    @DisplayName("frases de regalo sin tilde también cuentan")
    void regaloSinTilde() {
        assertThat(helper.isGiftIntent("regalo de cumpleanos")).isTrue();
        assertThat(helper.isGiftIntent("algo para mi mama")).isTrue();
        assertThat(helper.isGiftIntent("algo para el dia de la madre")).isTrue();
        assertThat(helper.isGiftIntent("Feliz Cumpleaños")).isTrue();
        assertThat(helper.isGiftIntent("regalo de san valentín")).isTrue();
    }

    @Test
    @DisplayName("mensaje nulo o vacío no es regalo")
    void regaloNuloOVacio() {
        assertThat(helper.isGiftIntent(null)).isFalse();
        assertThat(helper.isGiftIntent("")).isFalse();
        assertThat(helper.isGiftIntent("   ")).isFalse();
    }

    @Test
    @DisplayName("exclusiones: se salta sea/tenga/lleve/traiga y de, y conserva tildes")
    void exclusiones() {
        assertThat(helper.extractNegations("que no sea azul")).containsExactly("azul");
        assertThat(helper.extractNegations("sin que sea caro")).containsExactly("caro");
        assertThat(helper.extractNegations("que no sea de madera")).containsExactly("madera");
        assertThat(helper.extractNegations("que no lleve plástico")).containsExactly("plástico");
        assertThat(helper.extractNegations("sin plástico")).containsExactly("plástico");
        assertThat(helper.extractNegations("no quiero de madera")).containsExactly("madera");
        assertThat(helper.extractNegations("que no tenga brillo")).containsExactly("brillo");
    }

    @Test
    @DisplayName("mensaje nulo o vacío no excluye nada")
    void exclusionesNulas() {
        assertThat(helper.extractNegations(null)).isEmpty();
        assertThat(helper.extractNegations("")).isEmpty();
        assertThat(helper.extractNegations("   ")).isEmpty();
    }
}
