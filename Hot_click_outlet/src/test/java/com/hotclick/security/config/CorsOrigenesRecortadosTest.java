package com.hotclick.security.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("[CORS] los orígenes configurados se recortan y nunca quedan vacíos")
class CorsOrigenesRecortadosTest {

    @Test
    void recortaEspaciosYDescartaEntradasVacias() {
        assertThat(SecurityConfig.origenesCors("https://a.com , https://b.com,"))
            .isEqualTo(List.of("https://a.com", "https://b.com"));
    }

    @Test
    void cadenaVaciaUsaElDefaultDelSpa() {
        assertThat(SecurityConfig.origenesCors(""))
            .isEqualTo(List.of("http://localhost:3000", "http://localhost:5173"));
    }

    @Test
    void soloEspaciosYComasUsaElDefaultDelSpa() {
        assertThat(SecurityConfig.origenesCors(" , "))
            .isEqualTo(List.of("http://localhost:3000", "http://localhost:5173"));
    }
}
