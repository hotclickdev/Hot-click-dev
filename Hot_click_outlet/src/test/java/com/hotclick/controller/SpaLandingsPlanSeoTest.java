package com.hotclick.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Las páginas viejas de planes y /vender redirigen con 301 a la landing de negocios")
class SpaLandingsPlanSeoTest {

    private final SpaController controller = new SpaController();

    @Test
    @DisplayName("Sin query: 301 a /para-negocios")
    void redirigeALandingDeNegocios() {
        ResponseEntity<Void> r = controller.landingsRetiradas(new MockHttpServletRequest());
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.MOVED_PERMANENTLY);
        assertThat(r.getHeaders().getFirst("Location")).isEqualTo("/para-negocios");
    }

    @Test
    @DisplayName("Conserva el query (campañas y UTM)")
    void conservaElQuery() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setQueryString("utm_source=ig");
        assertThat(controller.landingsRetiradas((HttpServletRequest) request).getHeaders().getFirst("Location"))
            .isEqualTo("/para-negocios?utm_source=ig");
    }

    @Test
    @DisplayName("Cubre todas las rutas retiradas, con y sin barra final")
    void cubreTodasLasRutas() throws Exception {
        var m = SpaController.class.getMethod("landingsRetiradas", HttpServletRequest.class);
        var rutas = m.getAnnotation(GetMapping.class).value();
        assertThat(rutas).containsExactlyInAnyOrder(
            "/emprende", "/emprende/", "/para-emprendedores", "/para-emprendedores/", "/para-pymes", "/para-pymes/",
            "/negocio-plus-plan", "/negocio-plus-plan/", "/planes", "/planes/", "/vender", "/vender/");
    }
}
