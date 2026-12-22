package com.hotclick.service.encargofoto;

import com.hotclick.service.encargofoto.EncargoFotoEntrada.Datos;
import com.hotclick.service.encargofoto.EncargoFotoEntrada.Peticion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("EncargoFotoEntrada: validación y limpieza")
class EncargoFotoEntradaTest {

    private static final String FOTO = "/api/servicios/fotos/11111111-2222-3333-4444-555555555555.jpg";

    @Test
    @DisplayName("Un invitado necesita correo o teléfono; con cuenta no")
    void contacto() {
        assertThatThrownBy(() -> EncargoFotoEntrada.validar(peticion("Silla verde", null, null, true, null, null), false))
            .hasMessageContaining("correo o un teléfono");
        assertThat(EncargoFotoEntrada.validar(peticion("Silla verde", null, null, true, null, null), true).correo()).isNull();
        assertThat(EncargoFotoEntrada.validar(peticion("Silla verde", null, "0000 0000", true, null, null), false).telefono())
            .isEqualTo("00000000");
    }

    @Test
    @DisplayName("Sin aceptar el uso de datos no hay encargo")
    void consentimiento() {
        assertThatThrownBy(() -> EncargoFotoEntrada.validar(peticion("Silla verde", "a@b.cr", null, false, null, null), false))
            .hasMessageContaining("aceptar");
    }

    @Test
    @DisplayName("La foto exige permiso aparte y solo acepta una referencia propia")
    void foto() {
        assertThat(EncargoFotoEntrada.validar(peticion("Silla verde", "a@b.cr", null, true, FOTO, true), false).foto()).isEqualTo(FOTO);
        assertThatThrownBy(() -> EncargoFotoEntrada.validar(peticion("Silla verde", "a@b.cr", null, true, FOTO, false), false))
            .hasMessageContaining("permiso");
        assertThatThrownBy(() -> EncargoFotoEntrada.validar(
            peticion("Silla verde", "a@b.cr", null, true, "https://ajeno.example/x.jpg", true), false))
            .hasMessageContaining("no es válida");
    }

    @Test
    @DisplayName("Quita HTML, incluso el escapado, y conserva el «&»")
    void limpia() {
        Datos d = EncargoFotoEntrada.validar(
            peticion("Mesa & silla <script>alert(1)</script>&lt;img src=x&gt;", "A@B.cr", null, true, null, null), false);
        assertThat(d.descripcion()).startsWith("Mesa & silla").doesNotContain("<", ">", "script");
        assertThat(d.correo()).isEqualTo("a@b.cr");
    }

    @Test
    @DisplayName("Máximo 3 negocios, y ninguno si no autorizó")
    void negocios() {
        List<String> cuatro = List.of("a", "b", "c", "d");
        assertThatThrownBy(() -> EncargoFotoEntrada.validar(conNegocios(cuatro, true), true)).hasMessageContaining("3 negocios");
        assertThat(EncargoFotoEntrada.validar(conNegocios(cuatro, false), true).negocios()).isEmpty();
        assertThat(EncargoFotoEntrada.validar(conNegocios(List.of("a", "a", "b"), true), true).negocios()).containsExactly("a", "b");
    }

    @Test
    @DisplayName("Correo, cantidad y presupuesto fuera de rango se rechazan")
    void rangos() {
        assertThatThrownBy(() -> EncargoFotoEntrada.validar(peticion("Silla verde", "no-es-correo", null, true, null, null), false))
            .hasMessageContaining("correo");
        assertThatThrownBy(() -> EncargoFotoEntrada.validar(
            new Peticion("Silla verde", 0, null, null, null, null, null, null, true, null, null, null), true))
            .hasMessageContaining("cantidad");
        assertThatThrownBy(() -> EncargoFotoEntrada.validar(
            new Peticion("Silla verde", null, -5, null, null, null, null, null, true, null, null, null), true))
            .hasMessageContaining("presupuesto");
    }

    private static Peticion peticion(String descripcion, String correo, String telefono, boolean privacidad,
                                     String foto, Boolean aceptaFoto) {
        return new Peticion(descripcion, null, null, null, correo, telefono, foto, aceptaFoto, privacidad, null, null, null);
    }

    private static Peticion conNegocios(List<String> slugs, boolean autoriza) {
        return new Peticion("Silla verde", null, null, null, null, null, null, null, true, autoriza, slugs, null);
    }
}
