package com.hotclick.service.apariencia;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

@DisplayName("Lista blanca de temas y modos de fondo de la tienda")
class TemaTiendaTest {

    @Test
    @DisplayName("Hay al menos 24 ids, sin repetir, con formato simple y dentro del largo de la columna")
    void listaSana() {
        assertThat(TemaTienda.IDS).hasSizeGreaterThanOrEqualTo(24).doesNotHaveDuplicates()
            .allMatch(id -> id.matches("[a-z0-9-]{1,40}"));
        assertThat(TemaTienda.MODOS_FONDO).contains(TemaTienda.MODO_POR_DEFECTO).allMatch(m -> m.length() <= 12);
    }

    @Test
    @DisplayName("Vacío: sin tema y modo por defecto; mayúsculas y espacios se normalizan")
    void normaliza() {
        assertThat(TemaTienda.normalizar(null)).isNull();
        assertThat(TemaTienda.normalizar("  ")).isNull();
        assertThat(TemaTienda.normalizar(" Cafeteria ")).isEqualTo("cafeteria");
        assertThat(TemaTienda.normalizarModo("")).isEqualTo("cubrir");
        assertThat(TemaTienda.normalizarModo("MOSAICO")).isEqualTo("mosaico");
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-existe", "cafeteria;", "<script>", "url(x)", "cubrir"})
    @DisplayName("Un tema fuera de la lista se rechaza")
    void temaFueraDeLista(String valor) {
        assertThatIllegalArgumentException().isThrownBy(() -> TemaTienda.normalizar(valor));
    }

    @ParameterizedTest
    @ValueSource(strings = {"cover", "cafeteria","cubrir;x"})
    @DisplayName("Un modo fuera de la lista se rechaza")
    void modoFueraDeLista(String valor) {
        assertThatIllegalArgumentException().isThrownBy(() -> TemaTienda.normalizarModo(valor));
    }
}
