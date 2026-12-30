package com.hotclick.service.publicchat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Chat de ficha: encuentra las medidas escritas y no corta el dato")
class PublicChatAdvisorMedidasTest {

    private final PublicChatAdvisorAnswers answers =
        new PublicChatAdvisorAnswers(new PublicChatIntentHelper());
    private final PublicChatMockResponses mock = new PublicChatMockResponses(answers);

    @Test
    @DisplayName("«¿De qué tamaño es?» responde la medida de la última línea de una ficha en lista")
    void tamano_ultimaLinea_fichaEnLista() {
        String r = mock.generarRespuestaMock(List.of(fichaTamano()), List.of(), "¿De qué tamaño es?", false);

        assertThat(r).contains("30 x 20 cm");
        assertThat(r).doesNotContain("no indica");
    }

    @Test
    @DisplayName("«¿Cuánto mide?» y «dimensiones» también reconocen la pregunta")
    void cuantoMideYDimensiones() {
        assertThat(answers.responder(fichaTamano(), "cuanto mide", false)).contains("30 x 20 cm");
        assertThat(answers.responder(fichaTamano(), "cuales son sus dimensiones", false)).contains("30 x 20 cm");
    }

    @Test
    @DisplayName("ancho y alto del texto de la ficha se buscan como palabra entera")
    void anchoAlto_palabraEntera() {
        Map<String, Object> ficha = fichaTamano();
        ficha.put("especificaciones", "Se usa cerca de un rancho\nAncho: 45 cm\nAlto: 40 cm");
        String r = answers.responder(ficha, "cuanto mide", false);

        assertThat(r).contains("45 cm").contains("40 cm").doesNotContain("rancho");
    }

    @Test
    @DisplayName("Encuentra la medida sin etiqueta: número seguido de cm, mm o m")
    void numeroConUnidad() {
        Map<String, Object> ficha = fichaTamano();
        ficha.put("especificaciones", "Caja de pino\n30 x 20 cm\nIncluye tapa");
        String r = answers.responder(ficha, "cuanto mide", false);

        assertThat(r).contains("30 x 20 cm").doesNotContain("pino");
    }

    @Test
    @DisplayName("No corta un decimal como «2.5 cm»")
    void decimal_noSeCorta() {
        Map<String, Object> ficha = fichaTamano();
        ficha.put("especificaciones", "El marco mide 2.5 cm de grosor.\nViene en dos colores.");
        String r = answers.responder(ficha, "cuanto mide", false);

        assertThat(r).contains("2.5 cm de grosor");
    }

    @Test
    @DisplayName("«vestido largo» sigue siendo una búsqueda, no una pregunta de ficha")
    void vestidoLargo_busqueda() {
        assertThat(answers.esPreguntaDeFicha("vestido largo")).isFalse();
    }

    @Test
    @DisplayName("La misma línea en dos campos no se repite en la respuesta")
    void lineaDuplicada_noSeRepite() {
        Map<String, Object> ficha = fichaTamano();
        ficha.put("descripcion_corta", "Medidas: 30 x 20 cm");
        ficha.put("descripcion_larga", "Medidas: 30 x 20 cm");
        String r = answers.responder(ficha, "cuanto mide", false);

        assertThat(r).containsOnlyOnce("Medidas: 30 x 20 cm");
    }

    @Test
    @DisplayName("recorte corta en el último espacio, no parte la palabra")
    void recorte_ultimoEspacio() {
        StringBuilder sb = new StringBuilder("Medidas: ");
        while (sb.length() < 400) sb.append("palabra ");
        String desc = sb.toString().trim();
        Map<String, Object> ficha = fichaTamano();
        ficha.put("especificaciones", desc);
        String r = answers.responder(ficha, "cuanto mide", false);

        assertThat(r).endsWith("…");
        String sinPuntos = r.substring(0, r.length() - 1);
        assertThat(desc.startsWith(sinPuntos)).isTrue();
        assertThat(desc.charAt(sinPuntos.length())).isEqualTo(' ');
    }

    @Test
    @DisplayName("Garantía de un día usa el singular")
    void garantia_unDia_singular() {
        Map<String, Object> ficha = fichaTamano();
        ficha.put("garantia_dias", 1);
        String r = answers.responder(ficha, "garantia", false);

        assertThat(r).contains("garantía de 1 día.").doesNotContain("días");
    }

    @Test
    @DisplayName("Sin medidas en la ficha: no inventa")
    void sinMedidas_noInventa() {
        Map<String, Object> ficha = fichaTamano();
        ficha.put("especificaciones", "Producto resistente.");
        String r = answers.responder(ficha, "cuanto mide", false);

        assertThat(r).contains("no indica talla ni medidas");
    }

    private static Map<String, Object> fichaTamano() {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("nombre_producto", "Caja de madera");
        f.put("descripcion_corta", "");
        f.put("descripcion_larga", "");
        f.put("especificaciones", "Material: madera de pino\nTamaño: 30 x 20 cm");
        f.put("como_usar", "");
        f.put("precio_venta", 5000);
        return f;
    }
}
