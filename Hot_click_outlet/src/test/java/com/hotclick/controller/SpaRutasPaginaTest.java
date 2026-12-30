package com.hotclick.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** F4-008 (QA 2026-12-20): rutas de la SPA que respondían 404 como documento aunque la app las pinta. */
@DisplayName("SpaController sirve index.html en rutas de página de la SPA (F4-008)")
class SpaRutasPaginaTest {

    @ParameterizedTest(name = "{0} reenvía a /index.html")
    @ValueSource(strings = {"/mis-pedidos/123", "/cuenta-suspendida", "/tienda-rapida/abc123", "/contenido/45"})
    void rutasDeLaSpaNoDan404(String ruta) throws Exception {
        SpaController controller = new SpaController();
        ReflectionTestUtils.setField(controller, "indexHtmlContent", "<html>base</html>");
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();
        mvc.perform(get(ruta)).andExpect(status().isOk()).andExpect(forwardedUrl("/index.html"));
    }
}
