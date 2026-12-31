package com.hotclick.controller.spa;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SpaSeoSupportEscapeTest {

    @Test
    void elMenorQueNoCierraElBloqueYElTextoSeConserva() throws Exception {
        String dato = "Mesa </script><b> \\ \"grande\"";

        String escapado = SpaSeoSupport.escJson(dato);

        assertThat(escapado).doesNotContain("<");
        assertThat(new ObjectMapper().readValue("\"" + escapado + "\"", String.class)).isEqualTo(dato);
    }
}
