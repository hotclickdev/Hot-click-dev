package com.hotclick.controller.producto;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProductoCatalogHandlerTamanoTest {
    @Test
    void tamanoFueraDeRangoSeSanea() {
        assertThat(ProductoCatalogHandler.tamanoPagina(0)).isEqualTo(12);
        assertThat(ProductoCatalogHandler.tamanoPagina(-5)).isEqualTo(12);
        assertThat(ProductoCatalogHandler.tamanoPagina(10_000)).isEqualTo(50);
        assertThat(ProductoCatalogHandler.tamanoPagina(24)).isEqualTo(24);
    }
}
