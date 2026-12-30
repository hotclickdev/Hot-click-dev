package com.hotclick.validation;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("[SEGURIDAD] @HttpsUrl: solo https con servidor, sin credenciales ni caracteres de control")
class HttpsUrlValidatorTest {

    private final HttpsUrlValidator validador = new HttpsUrlValidator();

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   "})
    @DisplayName("Sin contenido pasa: la obligatoriedad se pide aparte")
    void sinContenido_pasa(String valor) {
        assertThat(validador.isValid(valor, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "https://archivos.example/comprobante.pdf",
        "HTTPS://Archivos.Example/Comprobante.pdf",
        "https://archivos.example:8443/ruta/c.pdf?x=1&y=2#parte",
        "https://192.0.2.10/c.png",
        "  https://archivos.example/c.pdf  "})
    @DisplayName("Direcciones https con servidor pasan (con mayúsculas, puerto, consulta o espacios alrededor)")
    void https_pasa(String valor) {
        assertThat(validador.isValid(valor, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://archivos.example/c.pdf", "javascript:alert(1)", "data:text/html;base64,PHNjcmlwdD4=",
        "ftp://archivos.example/c.pdf", "file:///etc/passwd", "//archivos.example/c.pdf", "archivos.example/c.pdf",
        "https://", "https:///c.pdf", "https:c.pdf", "https://usuario:clave@archivos.example/c.pdf",
        "https://usuario@archivos.example/c.pdf", "https://archivos.example/mi comprobante.pdf",
        "https://archivos.example/c.pdf\r\nX: 1", "https://archivos.example/c.pdf\u0000", "https://[::1"})
    @DisplayName("Otros esquemas, sin servidor, con credenciales, con espacios o con caracteres de control no pasan")
    void noHttps_noPasa(String valor) {
        assertThat(validador.isValid(valor, null)).isFalse();
    }

    @Test
    @DisplayName("Un texto con espacios en medio no pasa aunque empiece con https://")
    void espacioEnMedio_noPasa() {
        assertThat(validador.isValid("https://archivos.example/a b", null)).isFalse();
    }
}
