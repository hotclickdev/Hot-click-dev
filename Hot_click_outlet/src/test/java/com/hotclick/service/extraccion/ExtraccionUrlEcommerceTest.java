package com.hotclick.service.extraccion;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Hallazgo 4: el filtro de tiendas mira el host, no una subcadena de la URL. */
@DisplayName("Hallazgo 4 | esUrlEcommerce por host")
class ExtraccionUrlEcommerceTest {

    @ParameterizedTest
    @ValueSource(strings = {
        "https://www.amazon.com/dp/B0", "https://articulo.mercadolibre.com.mx/x", "https://www.ebay.com/itm/1",
        "http://www.newegg.com/p/1"
    })
    void aceptaTiendas(String url) {
        assertThat(ExtraccionPrecioTextUtils.esUrlEcommerce(url)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://10.0.0.1/?amazon", "http://169.254.169.254/amazon/ebay", "https://evil.example/amazon.com",
        "file:///amazon", "ftp://amazon.com/", "no es url", "https://amazonx.example.com/"
    })
    void rechazaSubcadenas(String url) {
        assertThat(ExtraccionPrecioTextUtils.esUrlEcommerce(url)).isFalse();
    }
}
