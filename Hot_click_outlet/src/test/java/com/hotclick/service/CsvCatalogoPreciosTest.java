package com.hotclick.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CsvCatalogoPreciosTest {

    @Test
    void milesConPuntoComaYEspacioDanMilQuinientos() {
        assertThat(precio(",A,1.500\n")).isEqualTo(1500);
        assertThat(precio(",A,\"1,500\"\n")).isEqualTo(1500);
        assertThat(precio(",A,1500\n")).isEqualTo(1500);
        assertThat(precio(",A,₡1 500\n")).isEqualTo(1500);
        assertThat(precio(",A,\"₡1\u00A0500\"\n")).isEqualTo(1500);
        assertThat(precio(",A,₡12.900\n")).isEqualTo(12900);
        assertThat(precio(",A,1.250.000\n")).isEqualTo(1250000);
        assertThat(precio(";", "A;¢1.500\n")).isEqualTo(1500);
        assertThat(precio(";", "A;CRC 1500\n")).isEqualTo(1500);
        assertThat(precio(";", "A;crc1500\n")).isEqualTo(1500);
    }

    @Test
    void unoODosDigitosFinalesSonDecimalesYSeRedondean() {
        assertThat(precio(";", "A;1500,50\n")).isEqualTo(1501);
        assertThat(precio(";", "A;1.500,50\n")).isEqualTo(1501);
        assertThat(precio(",A,\"1,500.50\"\n")).isEqualTo(1501);
        assertThat(precio(",A,1500.5\n")).isEqualTo(1501);
        assertThat(precio(",A,\"12,5\"\n")).isEqualTo(13);
        assertThat(precio(";", "A;1500,4\n")).isEqualTo(1500);
    }

    @Test
    void formatoQueNoCalzaDaErrorConLaFila() {
        assertThatThrownBy(() -> CsvCatalogoParser.parsear("nombre,precioVenta\nA,1.50.0\n"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Fila 2").hasMessageContaining("1.50.0");
        assertThatThrownBy(() -> CsvCatalogoParser.parsear("nombre,precioVenta\nA,1.500\nB,12.3456\n"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Fila 3").hasMessageContaining("12.3456");
    }

    @Test
    void soloCifrasYSeparadores() {
        assertThatThrownBy(() -> CsvCatalogoParser.parsear("nombre,precioVenta\nA,NaN\n"))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Fila 2");
        assertThatThrownBy(() -> CsvCatalogoParser.parsear("nombre,precioVenta\nA,1e5\n"))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Fila 2");
        assertThatThrownBy(() -> CsvCatalogoParser.parsear("nombre,precioVenta\nA,5d\n"))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Fila 2");
        assertThatThrownBy(() -> CsvCatalogoParser.parsear("nombre,precioVenta\nA,3000000000\n"))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Fila 2");
        assertThatThrownBy(() -> CsvCatalogoParser.parsear("nombre,precioVenta\nA,-500\n"))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Fila 2");
    }

    @Test
    void montoCercanoAlLimiteDeLongConDecimalesNoSeVuelveNegativo() {
        assertThatThrownBy(() -> CsvCatalogoParser.parsear("nombre,precioVenta\nA,92233720368547758.07\n"))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Fila 2");
        assertThatThrownBy(() -> CsvCatalogoParser.parsear("nombre,precioVenta\nA,92233720368547758.05\n"))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Fila 2");
    }

    @Test
    void saltoDeLineaDentroDeComillasNoRompeLaFila() {
        String csv = "nombre,precioVenta,descripcion\n"
            + "\"Camisa\nazul\",1.500,\"desc\nlarga\"\n"
            + "B,2.000\n";
        var lista = CsvCatalogoParser.parsear(csv).orElseThrow();
        assertThat(lista).hasSize(2);
        assertThat(lista.get(0).getNombreProducto()).isEqualTo("Camisa\nazul");
        assertThat(lista.get(0).getPrecioVenta()).isEqualTo(1500);
        assertThat(lista.get(0).getDescripcionCorta()).isEqualTo("desc\nlarga");
        assertThat(lista.get(1).getPrecioVenta()).isEqualTo(2000);
    }

    @Test
    void laFilaDelErrorEsLaLineaDondeEmpiezaLaFila() {
        String csv = "nombre,precioVenta,descripcion\n"
            + "A,1.500,\"línea\ndos\"\n"
            + "B,abc\n";
        assertThatThrownBy(() -> CsvCatalogoParser.parsear(csv))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Fila 4");
    }

    @Test
    void elSeparadorEsPuntoYComaCuandoHayMasDeComa() {
        String csv = "nombre;\"des,c\";precioVenta\nCamisa;desc,con,comas;1.500\n";
        var lista = CsvCatalogoParser.parsear(csv).orElseThrow();
        assertThat(lista.get(0).getNombreProducto()).isEqualTo("Camisa");
        assertThat(lista.get(0).getPrecioVenta()).isEqualTo(1500);
        var coma = CsvCatalogoParser.parsear("nombre,precioVenta\nA,1.500\n").orElseThrow();
        assertThat(coma.get(0).getPrecioVenta()).isEqualTo(1500);
    }

    private static int precio(String fila) {
        int sep = fila.charAt(0) == ';' ? 1 : 0;
        return precio(sep == 1 ? ";" : ",", fila.substring(1));
    }

    private static int precio(String sepInicial, String filas) {
        var lista = CsvCatalogoParser.parsear("nombre" + sepInicial + "precioVenta\n" + filas).orElseThrow();
        return lista.get(0).getPrecioVenta();
    }
}
