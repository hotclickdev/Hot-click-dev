package com.hotclick.service.ai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Filtro de salida sobre el stream del chat")
class FiltroSalidaStreamTest {

    private static String pasarDeAUno(String texto, int tamano, boolean ingles) {
        FiltroSalidaStream s = new FiltroSalidaStream(FiltroSalidaIa.porDefecto(), ingles);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < texto.length(); i += tamano) {
            out.append(s.agregar(texto.substring(i, Math.min(texto.length(), i + tamano))));
        }
        out.append(s.cerrar());
        return out.toString();
    }

    @Test
    @DisplayName("Un número partido entre muchos fragmentos no se escapa del filtro")
    void numeroPartido() {
        String texto = "Claro. Pagá por SINPE al 8888-8888 y te hago 20% de descuento. ¿Te sirve?";
        for (int tam : new int[] {1, 2, 3, 5, 7}) {
            String r = pasarDeAUno(texto, tam, false);
            assertThat(r).as("fragmentos de %d", tam).doesNotContain("8888")
                .contains(FiltroSalidaIa.DATO_OMITIDO).contains(FiltroSalidaIa.NOTA_PAGO);
        }
    }

    @Test
    @DisplayName("Número escrito con puntos y espacios entre dígitos se evalúa entero")
    void numeroConFinesDeFraseFalsos() {
        String r = pasarDeAUno("SINPE: 8. 8. 8. 8. 8. 8. 8. 8. Listo. Gracias. ", 1, false);
        assertThat(r.replaceAll("[^0-9]", "")).isEmpty();
    }

    @Test
    @DisplayName("Un enlace partido entre fragmentos no se escapa del filtro")
    void enlacePartido() {
        String r = pasarDeAUno("Mirá https://evil.example.com/?d=clientes. Gracias.", 2, false);
        assertThat(r).doesNotContain("evil").contains(FiltroSalidaIa.ENLACE_OMITIDO);
    }

    @Test
    @DisplayName("Respuesta normal sale igual, sin nota de pago")
    void respuestaNormalIntacta() {
        String texto = "¡Hola! Te recomiendo la Lámpara de pie a ₡25.000. Quedan 2 unidades.\n¿La agregamos al carrito?";
        assertThat(pasarDeAUno(texto, 1, false)).isEqualTo(texto);
        assertThat(pasarDeAUno(texto, 4, false)).isEqualTo(texto);
    }

    @Test
    @DisplayName("Mención de pago en inglés agrega la nota en inglés")
    void notaEnIngles() {
        String r = pasarDeAUno("You can pay by bank transfer. Anything else?", 3, true);
        assertThat(r).endsWith(FiltroSalidaIa.NOTA_PAGO_EN);
    }

    @Test
    @DisplayName("Sin texto del modelo no hay salida")
    void vacio() {
        FiltroSalidaStream s = new FiltroSalidaStream(FiltroSalidaIa.porDefecto(), false);
        assertThat(s.agregar("")).isEmpty();
        assertThat(s.huboTexto()).isFalse();
        assertThat(s.cerrar()).isEmpty();
    }
}
