package com.hotclick.service.pos;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Receptor de la factura en caja: validación por tipo de identificación")
class ReceptorFacturaTest {

    private static final String NOMBRE = "Cliente de Prueba";
    private static final String CORREO = "prueba@example.com";

    @ParameterizedTest(name = "{0} {1} -> código {2}")
    @CsvSource({
        "fisica,1-1111-1111,01", "juridica,3-101-123456,02", "juridica,3101123456,02",
        "dimex,155812345678,03", "dimex,15581234567,03", "nite,2100123456,04",
        "extranjero,ab-12345,05", "01,111111111,01", "FISICA,111111111,01"})
    void aceptaFormatoDeCadaTipo(String tipo, String id, String codigo) {
        ReceptorFactura r = ReceptorFactura.validar(tipo, id, NOMBRE, CORREO);
        assertThat(r.tipo()).isEqualTo(codigo);
        assertThat(r.identificacion()).doesNotContain("-", " ");
        assertThat(r.nombre()).isEqualTo(NOMBRE);
        assertThat(r.correo()).isEqualTo(CORREO);
    }

    @ParameterizedTest
    @CsvSource({
        "fisica,12345678", "fisica,1234567890", "fisica,011111111", "fisica,abcdefghi",
        "juridica,123456789", "juridica,12345678901", "nite,123456789",
        "dimex,1234567890", "dimex,1234567890123", "extranjero,abc", "extranjero,"})
    @DisplayName("Rechaza formato que no corresponde al tipo, con mensaje fijo sin la identificación")
    void rechazaFormatoInvalido(String tipo, String id) {
        assertThatThrownBy(() -> ReceptorFactura.validar(tipo, id, NOMBRE, CORREO))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage(ReceptorFactura.MSG_IDENTIFICACION);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "pasaporte", "06", "99"})
    void rechazaTipoDesconocido(String tipo) {
        assertThatThrownBy(() -> ReceptorFactura.validar(tipo, "111111111", NOMBRE, CORREO))
            .hasMessage(ReceptorFactura.MSG_TIPO);
    }

    @Test
    void rechazaTipoNulo() {
        assertThatThrownBy(() -> ReceptorFactura.validar(null, "111111111", NOMBRE, CORREO))
            .hasMessage(ReceptorFactura.MSG_TIPO);
    }

    @Test
    void nombreObligatorioConTopeYSinControles() {
        assertThatThrownBy(() -> ReceptorFactura.validar("fisica", "111111111", "  ", CORREO)).hasMessage(ReceptorFactura.MSG_NOMBRE);
        assertThatThrownBy(() -> ReceptorFactura.validar("fisica", "111111111", null, CORREO)).hasMessage(ReceptorFactura.MSG_NOMBRE);
        assertThatThrownBy(() -> ReceptorFactura.validar("fisica", "111111111", "x".repeat(101), CORREO)).hasMessage(ReceptorFactura.MSG_NOMBRE);
        assertThatThrownBy(() -> ReceptorFactura.validar("fisica", "111111111", "Ana\u0000Mora", CORREO)).hasMessage(ReceptorFactura.MSG_NOMBRE);
        assertThat(ReceptorFactura.validar("fisica", "111111111", "x".repeat(100), CORREO).nombre()).hasSize(100);
        assertThat(ReceptorFactura.validar("fisica", "111111111", "  Ana   Mora  ", CORREO).nombre()).isEqualTo("Ana Mora");
    }

    @Test
    void nombreRechazaCaracteresNoAdmitidosPorXml() {
        for (String malo : new String[] {"Ana\uD800Mora", "Ana\uDC00", "Ana\uFFFEMora", "Ana\uFFFF", "Ana\u0008Mora", "Ana\u0085Mora"}) {
            assertThatThrownBy(() -> ReceptorFactura.validar("fisica", "111111111", malo, CORREO))
                .hasMessage(ReceptorFactura.MSG_NOMBRE);
        }
        // Pareja de sustitutos válida (emoji) y tildes siguen admitidos.
        assertThat(ReceptorFactura.validar("fisica", "111111111", "Caf\u00e9 \uD83D\uDE00 Mora", CORREO).nombre()).contains("Caf");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "sin-arroba", "a@b", "a b@example.com", "a@@example.com", "<x>@example.com"})
    void correoInvalido(String correo) {
        assertThatThrownBy(() -> ReceptorFactura.validar("fisica", "111111111", NOMBRE, correo)).hasMessage(ReceptorFactura.MSG_CORREO);
    }

    @Test
    void correoConTope() {
        String largo = "a".repeat(150) + "@example.com";
        assertThatThrownBy(() -> ReceptorFactura.validar("fisica", "111111111", NOMBRE, largo)).hasMessage(ReceptorFactura.MSG_CORREO);
        assertThatThrownBy(() -> ReceptorFactura.validar("fisica", "111111111", NOMBRE, null)).hasMessage(ReceptorFactura.MSG_CORREO);
    }

    @Test
    @DisplayName("El mensaje de error nunca contiene lo recibido")
    void mensajeNoFiltraDatos() {
        assertThatThrownBy(() -> ReceptorFactura.validar("fisica", "999888777666", NOMBRE, CORREO))
            .satisfies(e -> assertThat(e.getMessage()).doesNotContain("999888777666"));
    }

    @Test
    void desdeCuerpoSinReceptorEsNulo() {
        assertThat(ReceptorFactura.desdeCuerpo(null)).isNull();
    }

    @Test
    void desdeCuerpoValidaElMapa() {
        ReceptorFactura r = ReceptorFactura.desdeCuerpo(Map.of("tipoIdentificacion", "nite", "identificacion", "2100123456",
            "nombre", NOMBRE, "correo", CORREO, "campoDeMas", "ignorado"));
        assertThat(r.tipo()).isEqualTo("04");
        assertThatThrownBy(() -> ReceptorFactura.desdeCuerpo(Map.of("tipoIdentificacion", 1, "identificacion", 2)))
            .hasMessage(ReceptorFactura.MSG_TIPO);
        assertThatThrownBy(() -> ReceptorFactura.desdeCuerpo("texto")).isInstanceOf(IllegalArgumentException.class);
    }
}
