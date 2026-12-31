package com.hotclick.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Duración del token de acceso y nombre del equipo")
class SesionCortaYDispositivoTest {

    @Test
    @DisplayName("el token de acceso dura 15 minutos")
    void accesoDuraQuinceMinutos() {
        JwtUtil jwt = new JwtUtil();
        ReflectionTestUtils.setField(jwt, "secretKey","clave-solo-para-pruebas-de-al-menos-32-caracteres");

        String token = jwt.generateTokenFull("a@b.cr", 1L, "USUARIO_FINAL", null, null, java.util.List.of());

        long segundos = (jwt.extractExpiration(token).getTime() - jwt.extractIssuedAt(token).getTime()) / 1000;
        assertThat(segundos).isBetween(899L, 901L);
    }

    @Test
    @DisplayName("el nombre del equipo distingue navegador y sistema sin guardar el User-Agent")
    void etiqueta() {
        assertThat(EtiquetaDispositivo.de(
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36"))
            .isEqualTo("Chrome · Android");
        assertThat(EtiquetaDispositivo.de(
            "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"))
            .isEqualTo("Safari · iPhone");
        assertThat(EtiquetaDispositivo.de(
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36 Edg/130.0"))
            .isEqualTo("Edge · Windows");
        assertThat(EtiquetaDispositivo.de("curl/8.0")).isNull();
        assertThat(EtiquetaDispositivo.de(null)).isNull();
    }
}
