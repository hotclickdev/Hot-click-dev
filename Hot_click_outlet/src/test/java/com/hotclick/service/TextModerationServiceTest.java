package com.hotclick.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class TextModerationServiceTest {

    private final TextModerationService servicio = new TextModerationService();

    private static List<String> terminos(String campo) throws Exception {
        Field f = TextModerationService.class.getDeclaredField(campo);
        f.setAccessible(true);
        List<String> out = new ArrayList<>();
        for (Object o : (Collection<?>) f.get(null)) {
            out.add(String.valueOf(o).toLowerCase(Locale.ROOT));
        }
        return out;
    }

    @Test
    @DisplayName("cada término de las dos listas se rechaza solo, en mayúsculas y con '!' al final")
    void rechazaCadaTermino() throws Exception {
        List<String> terminos = new ArrayList<>(terminos("BLOCKED_WORDS"));
        terminos.addAll(terminos("BLOCKED_PHRASES"));
        assertThat(terminos).isNotEmpty();

        for (String termino : terminos) {
            assertThat(servicio.moderar(termino).safe())
                .as("solo: %s", termino).isFalse();
            assertThat(servicio.moderar(termino.toUpperCase(Locale.ROOT)).safe())
                .as("en mayúsculas: %s", termino).isFalse();
            assertThat(servicio.moderar(termino + "!").safe())
                .as("seguido de '!': %s", termino).isFalse();
        }
    }

    @Test
    @DisplayName("las tallas XXX-L, XXX Large y talla XXXL pasan")
    void tallas() {
        assertThat(servicio.moderar("XXX-L").safe()).isTrue();
        assertThat(servicio.moderar("XXX Large").safe()).isTrue();
        assertThat(servicio.moderar("talla XXXL").safe()).isTrue();
        assertThat(servicio.moderar("XXX-L!").safe()).isTrue();
        assertThat(servicio.moderar("XXX-L+").safe()).isTrue();
        assertThat(servicio.moderar("XXX-L|").safe()).isTrue();
        assertThat(servicio.moderar("¡Camiseta XXX Large!").safe()).isTrue();
        assertThat(servicio.moderar("Camiseta XXX Large+").safe()).isTrue();
        assertThat(servicio.moderar("Camiseta XXX Large|").safe()).isTrue();
    }

    @Test
    @DisplayName("texto normal con signos, vacío y nulo pasan")
    void textosInofensivos() {
        assertThat(servicio.moderar("¡Gran oferta! Camiseta de algodón talla M + envío gratis").safe()).isTrue();
        assertThat(servicio.moderar("").safe()).isTrue();
        assertThat(servicio.moderar("   ").safe()).isTrue();
        assertThat(servicio.moderar((String) null).safe()).isTrue();
    }
}
