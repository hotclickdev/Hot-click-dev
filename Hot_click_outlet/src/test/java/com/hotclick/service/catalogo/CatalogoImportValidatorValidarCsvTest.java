package com.hotclick.service.catalogo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("validarCsv: extensión y contenido textual")
class CatalogoImportValidatorValidarCsvTest {

    private final CatalogoImportValidator validator = new CatalogoImportValidator();

    private MockMultipartFile csv(String nombre, byte[] contenido) {
        return new MockMultipartFile("archivo", nombre, "text/csv", contenido);
    }

    private byte[] conNulFinal(String texto) {
        byte[] base = texto.getBytes(StandardCharsets.UTF_8);
        byte[] conNul = new byte[base.length + 1];
        System.arraycopy(base, 0, conNul, 0, base.length);
        conNul[conNul.length - 1] = 0x00;
        return conNul;
    }

    @Test
    @DisplayName("CSV válido con extensión .csv se acepta")
    void csvValido() {
        assertThatCode(() -> validator.validarCsv(
            csv("catalogo.csv", "nombre,precio\nCafé,2500\n".getBytes(StandardCharsets.UTF_8))))
            .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Archivo .txt válido se acepta")
    void txtValido() {
        assertThatCode(() -> validator.validarCsv(
            csv("catalogo.TXT", "nombre,precio\nCafé,2500\n".getBytes(StandardCharsets.UTF_8))))
            .doesNotThrowAnyException();
    }

    @Test
    @DisplayName(".exe se rechaza por extensión inválida")
    void exeRechazado() {
        assertThatThrownBy(() -> validator.validarCsv(
            csv("instalador.exe", "MZ...".getBytes(StandardCharsets.UTF_8))))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName(".jpg se rechaza por extensión inválida")
    void jpgRechazado() {
        assertThatThrownBy(() -> validator.validarCsv(
            csv("foto.jpg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF})))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Sin extensión se rechaza")
    void sinExtensionRechazado() {
        assertThatThrownBy(() -> validator.validarCsv(
            csv("archivo", "nombre,precio\n".getBytes(StandardCharsets.UTF_8))))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Contenido con byte NUL se rechaza aunque la extensión sea válida")
    void byteNulRechazado() {
        assertThatThrownBy(() -> validator.validarCsv(
            csv("catalogo.csv", conNulFinal("nombre,precio\nCafé,2500\n"))))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("NUL");
    }
}
