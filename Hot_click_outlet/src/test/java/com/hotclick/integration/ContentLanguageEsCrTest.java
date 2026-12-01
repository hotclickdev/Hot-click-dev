package com.hotclick.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

/**
 * QA 30-nov, B13: el HTML del SPA salía con Content-Language: en-US (tomado del Accept-Language
 * del navegador). El sitio es en español: el locale es fijo es-CR (ContentLanguageFilter + resolver fijo).
 */
@DisplayName("Content-Language es-CR en el HTML del SPA")
class ContentLanguageEsCrTest extends BaseIntegrationTest {

    @ParameterizedTest(name = "{0} con navegador en-US → Content-Language es-CR")
    @ValueSource(strings = {"/", "/terminos", "/privacidad", "/carrito"})
    void htmlSaleEnEspanolCr(String ruta) throws Exception {
        mockMvc.perform(get(ruta).accept(MediaType.TEXT_HTML).header("Accept-Language", "en-US,en;q=0.9"))
            .andExpect(header().string("Content-Language", "es-CR"));
    }
}
