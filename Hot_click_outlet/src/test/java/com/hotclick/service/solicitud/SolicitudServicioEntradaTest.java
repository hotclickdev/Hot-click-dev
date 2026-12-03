package com.hotclick.service.solicitud;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Entrada pública de una solicitud de búsqueda")
class SolicitudServicioEntradaTest {

    @Test
    void exigeDescripcionYRecortaVacios() {
        SolicitudServicioEntrada.Datos datos = SolicitudServicioEntrada.validar(Map.of(
            "descripcion", "  Busco el reloj de la foto  ",
            "nombreContacto", "   ",
            "fotosUrls", "[\"/api/servicios/fotos/123e4567-e89b-12d3-a456-426614174000.jpg\"]"
        ));

        assertThat(datos.descripcion()).isEqualTo("Busco el reloj de la foto");
        assertThat(datos.nombre()).isNull();
        assertThat(datos.fotosUrls()).isEqualTo("[\"/api/servicios/fotos/123e4567-e89b-12d3-a456-426614174000.jpg\"]");
    }

    @Test
    void rechazaUrlQueNoSeaHttps() {
        Map<String, String> body = new HashMap<>();
        body.put("descripcion", "Busco un reloj");
        body.put("fotosUrls", "[\"javascript:alert(1)\"]");

        assertThatThrownBy(() -> SolicitudServicioEntrada.validar(body))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Las fotos de la solicitud no son válidas");
    }

    @Test
    @DisplayName("hallazgo 2: no acepta URLs (ni externas ni del bucket público), solo referencias a fotos privadas")
    void rechazaUrlsAunqueSeanHttps() {
        for (String url : new String[] {"https://cdn.example/reloj.jpg", "https://bucket.test/media/Servicios/x.jpg",
                "/api/servicios/fotos/no-es-uuid.jpg", "/api/servicios/fotos/123e4567-e89b-12d3-a456-426614174000.gif"}) {
            Map<String, String> body = new HashMap<>();
            body.put("descripcion", "Busco un reloj");
            body.put("fotosUrls", "[\"" + url + "\"]");
            assertThatThrownBy(() -> SolicitudServicioEntrada.validar(body)).as(url)
                .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void rechazaDescripcionEnorme() {
        assertThatThrownBy(() -> SolicitudServicioEntrada.validar(Map.of(
            "descripcion", "a".repeat(SolicitudServicioEntrada.DESCRIPCION_MAX + 1)
        ))).isInstanceOf(IllegalArgumentException.class)
            .hasMessage("La descripción es demasiado larga");
    }
}
