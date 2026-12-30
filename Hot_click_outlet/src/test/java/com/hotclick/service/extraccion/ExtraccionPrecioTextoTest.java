package com.hotclick.service.extraccion;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ExtraccionPrecioTextoTest {

    private static Integer p(String t) {
        return ExtraccionPrecioTextUtils.parsearPrecio(t);
    }

    @Test
    void dolaresConMiles() {
        assertEquals(1299, p("$1,299.99"));
        assertEquals(1299, p("1.299,99"));
        assertEquals(1299, p("1.299 USD"));
    }

    @Test
    void rangoTomaElPrimerMonto() {
        assertEquals(12, p("$12.99 - $24.99"));
    }

    @Test
    void casosBase() {
        assertEquals(12, p("12,99"));
        assertEquals(1299, p("1,299.99"));
        assertNull(p("Texto sin números"));
    }

    @Test
    void ceroPuntoTresCifrasEsDecimal() {
        assertEquals(0, p("0.999"));
    }

    @Test
    void comaRepetidaSonMiles() {
        assertEquals(1234567, p("1,234,567"));
    }

    @Test
    void decimalesSeDescartan() {
        assertEquals(12, p("12.5"));
    }

    @Test
    void nuloYVacio() {
        assertNull(p(null));
        assertNull(p(""));
        assertNull(p("   "));
    }

    @Test
    void soloLetras() {
        assertNull(p("abc def"));
    }

    @Test
    void montoSinSeparadorDeMilesNoSeCorta() {
        ExtraccionPrecioRegexExtractor extractor = new ExtraccionPrecioRegexExtractor();
        assertEquals("1500", extractor.extraerTextoPrecio("Precio $1500"));
        assertEquals("1500", extractor.extraerTextoPrecio("1500 USD"));
        assertEquals("1,299.99", extractor.extraerTextoPrecio("USD 1,299.99"));
        assertEquals("12.99", extractor.extraerTextoPrecio("$12.99"));
    }

    @Test
    void numeroEnorme() {
        assertNull(p("99999999999999999999999"));
    }
}
