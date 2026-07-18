package com.hotclick.utils;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ColonesTest {

    // separador de miles real de es-CR según el CLDR del JDK en uso
    private static final char SEP =
        DecimalFormatSymbols.getInstance(Locale.forLanguageTag("es-CR")).getGroupingSeparator();

    @Test
    void formatIncluyeSimboloYAgrupacion() {
        assertEquals("₡1" + SEP + "234" + SEP + "567", Colones.format(1234567));
    }

    @Test
    void numeroSinSimbolo() {
        assertEquals("1" + SEP + "234" + SEP + "567", Colones.numero(1234567L));
    }

    @Test
    void montoNuloEsCero() {
        assertEquals("₡0", Colones.format(null));
        assertEquals("0", Colones.numero(null));
    }

    @Test
    void bigDecimalTruncaDecimales() {
        // regla del proyecto: montos enteros en colones, sin decimales
        assertEquals("₡1" + SEP + "500", Colones.format(new BigDecimal("1500.75")));
    }

    @Test
    void montosPequenosSinAgrupacion() {
        assertEquals("₡999", Colones.format(999));
    }
}
