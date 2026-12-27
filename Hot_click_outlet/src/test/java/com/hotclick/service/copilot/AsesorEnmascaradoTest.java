package com.hotclick.service.copilot;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Asesor: enmascarado del texto que va a soporte")
class AsesorEnmascaradoTest {

    private static String m(String s) { return AsesorEnmascarado.enmascarar(s).texto(); }

    @Test
    void ocultaContrasenasTarjetasCorreosTelefonosYCedulas() {
        assertThat(m("mi contraseña es Hunter2xx y no entra")).doesNotContain("Hunter2xx");
        assertThat(m("password: abc12345")).doesNotContain("abc12345");
        assertThat(m("la tarjeta 4111 1111 1111 1111 falla")).doesNotContain("4111");
        assertThat(m("escribe a marta.cr@correo.com")).doesNotContain("marta.cr@correo.com");
        assertThat(m("llamar al +506 8888 8888")).doesNotContain("8888");
        assertThat(m("mi cédula 1-0234-0567")).doesNotContain("0234");
        assertThat(m("jurídica 3-101-123456")).doesNotContain("123456");
        assertThat(m("Authorization: Bearer abcdefgh12345678")).doesNotContain("abcdefgh12345678");
        assertThat(m("clave api 9f8e7d6c5b4a39281716f5e4d3c2b1a09f8e7d6c")).doesNotContain("9f8e7d6c5b4a3928");
    }

    @Test
    void ocultaDatosDeClientesConEtiqueta() {
        String r = m("Cliente: Juan Pérez Mora, dirección: 200 m norte de la iglesia");
        assertThat(r).doesNotContain("Juan").doesNotContain("iglesia").contains(AsesorEnmascarado.OCULTO);
    }

    @Test
    void noTocaLoQueSoporteNecesita() {
        String t = "El pedido ORD-2026-00123 de ₡1.250.000 el 2026-12-27 da error en Facturas, versión 2026-12-27";
        assertThat(m(t)).isEqualTo(t);
    }

    @Test
    void cuentaYMuestraLasPartesOcultas() {
        var r = AsesorEnmascarado.enmascarar("correo a@b.cr y otro c@d.cr");
        assertThat(r.ocultos()).isEqualTo(2);
        assertThat(r.partes()).anyMatch(p -> p.oculto() && p.texto().equals("a@b.cr"));
    }

    @Test
    void esIdempotente() {
        String una = m("clave: secreto123 y tel 8888-7777");
        assertThat(m(una)).isEqualTo(una);
    }
}
