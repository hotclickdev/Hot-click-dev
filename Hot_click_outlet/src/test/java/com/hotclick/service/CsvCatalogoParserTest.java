package com.hotclick.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CsvCatalogoParserTest {

    @Test
    void plantillaDeQaSeLeeSinIa() {
        String csv = "nombreProducto,precioVenta,precioCompra,stockActual,sku\n"
            + "QA-TEST Import 1610-1,1200,500,3,QATEST-IMP1610-1\n"
            + "\"Taza, grande\",1300,,2,\n";
        var lista = CsvCatalogoParser.parsear(csv).orElseThrow();
        assertThat(lista).hasSize(2);
        assertThat(lista.get(0).getPrecioVenta()).isEqualTo(1200);
        assertThat(lista.get(0).getStockActual()).isEqualTo(3);
        assertThat(lista.get(1).getNombreProducto()).isEqualTo("Taza, grande");
        assertThat(lista.get(1).getPrecioCompra()).isNull();
    }

    @Test
    void numeroInvalidoDiceLaFila() {
        String csv = "nombre;precio\nPulsera;abc\n";
        assertThatThrownBy(() -> CsvCatalogoParser.parsear(csv))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Fila 2");
    }

    @Test
    void lasPulgadasNoJuntanFilas() {
        var lista = CsvCatalogoParser.parsear("nombre,precio\nPantalla 24\",100\nPantalla 32\",200\n").orElseThrow();
        assertThat(lista).extracting(p -> p.getNombreProducto())
            .containsExactly("Pantalla 24\"", "Pantalla 32\"");
        assertThat(lista).extracting(p -> p.getPrecioVenta()).containsExactly(100, 200);
    }

    @Test
    void comillaSinCerrarDiceLaFila() {
        assertThatThrownBy(() -> CsvCatalogoParser.parsear("nombre;precio\nSilla;10\n\"Mesa;20\nBanco;30\n"))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Fila 3");
    }

    @Test
    void comillasAlInicioDelCampoSiguenPermitiendoVariasLineas() {
        var lista = CsvCatalogoParser.parsear("nombre;precio;descripcion\nSilla;10;\"dos\n\"\"lineas\"\"\"\n").orElseThrow();
        assertThat(lista).singleElement()
            .satisfies(p -> assertThat(p.getDescripcionCorta()).isEqualTo("dos\n\"lineas\""));
    }

    @Test
    @Timeout(10)
    void muchasComillasEnUnCampoNoCuestanCuadratico() {
        String comillas = "\"".repeat(1_000_000);
        var lista = CsvCatalogoParser.parsear("nombre,precio\nx" + comillas + ",100\n").orElseThrow();
        assertThat(lista).singleElement().satisfies(p -> assertThat(p.getPrecioVenta()).isEqualTo(100));
    }

    @Test
    @Timeout(10)
    void espaciosAntesDeMuchasComillasNoCuestanCuadratico() {
        String campo = " ".repeat(1_000_000) + "x" + "\"".repeat(1_000_000);
        var lista = CsvCatalogoParser.parsear("nombre,precio\n" + campo + ",100\n").orElseThrow();
        assertThat(lista).singleElement().satisfies(p -> assertThat(p.getPrecioVenta()).isEqualTo(100));
    }

    @Test
    void soloUnParDeComillasNoRompe() {
        assertThat(CsvCatalogoParser.parsear("\"\"")).isEmpty();
    }

    @Test
    void columnasDesconocidasVanALaIa() {
        assertThat(CsvCatalogoParser.parsear("articulo,valor\nx,1\n")).isEmpty();
    }
}
