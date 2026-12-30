package com.hotclick.service.shoppingassistant;

import com.hotclick.rag.pipeline.RagResult;
import com.hotclick.service.ai.FiltroSalidaIa;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** La respuesta del asistente de compras sale sin contactos ni datos internos. Modelo simulado. */
class AsistenteRespuestaFiltroTest {

    private final AsistenteRespuestaFiltro filtro = new AsistenteRespuestaFiltro(FiltroSalidaIa.porDefecto());

    @ParameterizedTest
    @ValueSource(strings = {
        "Es el id_producto: 4512 de la lista",
        "Tiene empresaId=4512",
        "Su ID interno 4512",
        "El ID del negocio es 4512",
        "El costo de compra es ₡4512",
        "Precio de costo: 4512 colones",
        "El precio de compra del proveedor es ₡4512",
        "Precio de compra al proveedor: ₡4512",
        "Precio de compra interno: 4512 colones",
        "Precio interno de compra: 4512",
        "Margen de ganancia del 4512 %",
        "Margen: 45 %",
        "The cost price is $4512",
        "Escribime a ventas@ejemplo.com",
        "Llamá al 8888-4512"
    })
    void quitaLoInterno(String texto) {
        String salida = filtro.filtrar(resultado(texto, List.of())).respuesta();
        assertThat(salida).contains(FiltroSalidaIa.DATO_OMITIDO)
            .doesNotContain("4512").doesNotContain("45 %").doesNotContain("ventas@ejemplo.com");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "El costo de envío es ₡3.500 y llega en 2 días.",
        "Tiene un margen de 2 cm alrededor.",
        "Cuesta ₡12.500 y hay 3 unidades.",
        "El modelo X200 trae 4 puertos USB.",
        "Es un buen precio de compra para regalar.",
        "El precio de compra es ₡12.500 con envío incluido.",
        "Precio de compra: 12500 colones"
    })
    void noTocaLoQueElCompradorSiNecesita(String texto) {
        assertThat(filtro.filtrar(resultado(texto, List.of())).respuesta()).isEqualTo(texto);
    }

    @Test
    void losBotonesConDatosSeDescartanYLosDemasQuedan() {
        RagResult r = filtro.filtrar(new RagResult("Listo", List.of(),
            List.of("Hogar", "Llamar 8888-4512"), List.of("Ver ofertas", "id_producto 4512"), 10, 5));
        assertThat(r.categorias()).containsExactly("Hogar");
        assertThat(r.opts()).containsExactly("Ver ofertas");
        assertThat(r.tokensEntrada()).isEqualTo(10);
        assertThat(r.tokensSalida()).isEqualTo(5);
    }

    private static RagResult resultado(String texto, List<String> opts) {
        return new RagResult(texto, List.of(), List.of(), opts, 0, 0);
    }
}
