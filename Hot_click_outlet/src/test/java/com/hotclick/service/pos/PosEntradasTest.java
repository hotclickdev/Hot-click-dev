package com.hotclick.service.pos;

import com.hotclick.exception.PosValidacionException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("PosEntradas: validación de entradas de la caja (F2-03/04/05/12)")
class PosEntradasTest {

    @Test
    void montoInicialAusenteEsCero() {
        assertThat(PosEntradas.montoInicial(null)).isZero();
    }

    @Test
    void montoInicialAceptaLimitesYTexto() {
        assertThat(PosEntradas.montoInicial(0)).isZero();
        assertThat(PosEntradas.montoInicial(10_000_000)).isEqualTo(10_000_000);
        assertThat(PosEntradas.montoInicial("25000")).isEqualTo(25000);
        assertThat(PosEntradas.montoInicial(500.0)).isEqualTo(500);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-500", "abc", "9999999999", "2147483647", "10000001", "1.5", "", "  ", "1e3x", "NaN"})
    void montoInicialInvalidoDa400ConCodigo(String crudo) {
        assertThatThrownBy(() -> PosEntradas.montoInicial(crudo))
            .isInstanceOf(PosValidacionException.class)
            .satisfies(e -> assertThat(((PosValidacionException) e).datos())
                .containsEntry("codigo", PosValidacionException.MONTO_INICIAL));
    }

    @Test
    void montoInicialRechazaTiposRaros() {
        assertThatThrownBy(() -> PosEntradas.montoInicial(java.util.List.of(1))).isInstanceOf(PosValidacionException.class);
        assertThatThrownBy(() -> PosEntradas.montoInicial(true)).isInstanceOf(PosValidacionException.class);
        assertThatThrownBy(() -> PosEntradas.montoInicial(-1)).isInstanceOf(PosValidacionException.class);
        assertThatThrownBy(() -> PosEntradas.montoInicial(Long.MAX_VALUE)).isInstanceOf(PosValidacionException.class);
    }

    @Test
    void montoDeclaradoCeroEsValido() {
        assertThat(PosEntradas.montoDeclarado(0)).isZero();
        assertThat(PosEntradas.montoDeclarado(null)).isZero();
        assertThatThrownBy(() -> PosEntradas.montoDeclarado(-1))
            .isInstanceOf(PosValidacionException.class);
        assertThatThrownBy(() -> PosEntradas.montoDeclarado("x"))
            .isInstanceOf(PosValidacionException.class);
    }

    @Test
    void notasSoloTextoYConTope() {
        assertThat(PosEntradas.notas(null)).isNull();
        assertThat(PosEntradas.notas("ok")).isEqualTo("ok");
        assertThatThrownBy(() -> PosEntradas.notas(12)).isInstanceOf(PosValidacionException.class);
        assertThatThrownBy(() -> PosEntradas.notas("x".repeat(501))).isInstanceOf(PosValidacionException.class);
    }

    @Test
    void descuentoNegativoRechazado() {
        assertThat(PosEntradas.descuento(null)).isZero();
        assertThat(PosEntradas.descuento(0)).isZero();
        assertThat(PosEntradas.descuento(100)).isEqualTo(100);
        assertThatThrownBy(() -> PosEntradas.descuento(-1)).isInstanceOf(PosValidacionException.class);
    }

    @Test
    void descuentoNoPasaDelSubtotalPeroPuedeSerIgual() {
        assertThatCode(() -> PosEntradas.descuentoContraSubtotal(0, 5000)).doesNotThrowAnyException();
        assertThatCode(() -> PosEntradas.descuentoContraSubtotal(5000, 5000)).doesNotThrowAnyException();
        assertThatThrownBy(() -> PosEntradas.descuentoContraSubtotal(5001, 5000))
            .isInstanceOf(PosValidacionException.class)
            .satisfies(e -> assertThat(((PosValidacionException) e).getCodigo()).isEqualTo(PosValidacionException.DESCUENTO));
    }

    @Test
    void montoRecibidoEfectivo() {
        assertThatCode(() -> PosEntradas.montoRecibidoEfectivo(null, 5000)).doesNotThrowAnyException();
        assertThatCode(() -> PosEntradas.montoRecibidoEfectivo(5000, 5000)).doesNotThrowAnyException();
        assertThatCode(() -> PosEntradas.montoRecibidoEfectivo(20000, 5000)).doesNotThrowAnyException();
        assertThatThrownBy(() -> PosEntradas.montoRecibidoEfectivo(4999, 5000))
            .satisfies(e -> assertThat(((PosValidacionException) e).getCodigo())
                .isEqualTo(PosValidacionException.MONTO_RECIBIDO_INSUFICIENTE));
        assertThatThrownBy(() -> PosEntradas.montoRecibidoEfectivo(5, 34900))
            .isInstanceOf(PosValidacionException.class);
        assertThatThrownBy(() -> PosEntradas.montoRecibidoEfectivo(-1, 0))
            .satisfies(e -> assertThat(((PosValidacionException) e).getCodigo())
                .isEqualTo(PosValidacionException.MONTO_RECIBIDO));
        assertThatThrownBy(() -> PosEntradas.montoRecibidoEfectivo(PosEntradas.RECIBIDO_MAXIMO + 1, 100))
            .satisfies(e -> assertThat(((PosValidacionException) e).getCodigo())
                .isEqualTo(PosValidacionException.MONTO_RECIBIDO));
    }

    @Test
    void clienteNuevoValido() {
        assertThatCode(() -> PosEntradas.clienteNuevo("Juan Pérez-Mora", "8888-1234", "juan@correo.cr")).doesNotThrowAnyException();
        assertThatCode(() -> PosEntradas.clienteNuevo("María O'Neil", null, null)).doesNotThrowAnyException();
        assertThatCode(() -> PosEntradas.clienteNuevo("Ana", "+506 8888 1234", "")).doesNotThrowAnyException();
        assertThatCode(() -> PosEntradas.clienteNuevo("Ana", "00000000", null)).doesNotThrowAnyException();
        assertThatCode(() -> PosEntradas.clienteNuevo("Ana", null, "maria.o'neil@correo.cr")).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"<script>alert(1)</script>", "Robert'); DROP TABLE x;--", "a=b", "x{{7*7}}", "Pepe\u0000", "Ana\nLinea"})
    void clienteNombreConMarcadoRechazado(String nombre) {
        assertThatThrownBy(() -> PosEntradas.clienteNuevo(nombre, null, null)).isInstanceOf(PosValidacionException.class);
    }

    @Test
    void clienteNombreVacioOLargo() {
        assertThatThrownBy(() -> PosEntradas.clienteNuevo(" ", null, null)).isInstanceOf(PosValidacionException.class);
        assertThatThrownBy(() -> PosEntradas.clienteNuevo(null, null, null)).isInstanceOf(PosValidacionException.class);
        assertThatThrownBy(() -> PosEntradas.clienteNuevo("a".repeat(101), null, null)).isInstanceOf(PosValidacionException.class);
        assertThatCode(() -> PosEntradas.clienteNuevo("a".repeat(100), null, null)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "12", "88888888888888888888888", "<b>8888</b>", "8888;DROP"})
    void clienteTelefonoInvalido(String tel) {
        assertThatThrownBy(() -> PosEntradas.clienteNuevo("Ana", tel, null))
            .satisfies(e -> assertThat(((PosValidacionException) e).getCodigo())
                .isEqualTo(PosValidacionException.CLIENTE_TELEFONO));
    }

    @ParameterizedTest
    @ValueSource(strings = {"sinarroba", "a@b", "a b@c.cr", "<x>@c.cr", "a@c.cr,b@c.cr", "a@c'x.cr"})
    void clienteCorreoInvalido(String correo) {
        assertThatThrownBy(() -> PosEntradas.clienteNuevo("Ana", null, correo))
            .satisfies(e -> assertThat(((PosValidacionException) e).getCodigo())
                .isEqualTo(PosValidacionException.CLIENTE_CORREO));
    }
}
