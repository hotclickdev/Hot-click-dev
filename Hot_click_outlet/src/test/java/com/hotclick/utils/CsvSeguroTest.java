package com.hotclick.utils;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("CsvSeguro: neutraliza formulas y entrecomilla")
class CsvSeguroTest {

    @ParameterizedTest
    @ValueSource(strings = {
        "=1+1", "+SUMA(A1)", "-2+3", "@SUM(A1)", "\tcmd", "\rcmd",
        "  =1+1", "⁠=1+1", "​=1+1", "﻿=1+1", " =1+1", "　=1+1",
        "‎=1+1", "­=1+1", "＝1+1", "＋1", "－1", "＠SUM(A1)",
        "=HYPERLINK(\"http://x\")"})
    void neutralizaFormulas(String entrada) {
        assertThat(CsvSeguro.neutralizar(entrada)).isEqualTo("'" + entrada);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-5", "-5.5", "+50688881234", "5", "Juan", "", "a=b", "O'Brien"})
    void noTocaLegitimos(String entrada) {
        assertThat(CsvSeguro.neutralizar(entrada)).isEqualTo(entrada);
    }

    @Test
    void telefonoConSeparadoresSeNeutraliza() {
        assertThat(CsvSeguro.neutralizar("+506 8888-8888")).isEqualTo("'+506 8888-8888");
        assertThat(CsvSeguro.neutralizar("+506-8888-8888")).isEqualTo("'+506-8888-8888");
    }

    @Test
    void entradaHostilLargaNoCuelga() {
        String hostil = "+1" + "1".repeat(5000) + "x";
        org.junit.jupiter.api.Assertions.assertTimeout(java.time.Duration.ofSeconds(2),
            () -> CsvSeguro.neutralizar(hostil));
        assertThat(CsvSeguro.neutralizar(hostil)).startsWith("'");
    }

    @Test
    void nuloEsVacio() {
        assertThat(CsvSeguro.celda(null)).isEmpty();
        assertThat(CsvSeguro.neutralizar(null)).isEmpty();
    }

    @Test
    void entrecomillaYDuplicaComillas() {
        assertThat(CsvSeguro.celda("a;b")).isEqualTo("\"a;b\"");
        assertThat(CsvSeguro.celda("a,b")).isEqualTo("\"a,b\"");
        assertThat(CsvSeguro.celda("di \"hola\"")).isEqualTo("\"di \"\"hola\"\"\"");
        assertThat(CsvSeguro.celda("a\rb")).isEqualTo("\"a\rb\"");
        assertThat(CsvSeguro.celda("a\nb")).isEqualTo("\"a\nb\"");
        assertThat(CsvSeguro.celda("simple")).isEqualTo("simple");
    }

    @Test
    void neutralizaYEntrecomillaJuntos() {
        assertThat(CsvSeguro.celda("=A1,B1")).isEqualTo("\"'=A1,B1\"");
    }
}
