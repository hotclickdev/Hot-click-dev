package com.hotclick.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** /privacidad y /terminos son públicas: el titular se lee sin sesión, con los valores de la configuración. */
@DisplayName("GET /api/legal/titular")
@TestPropertySource(properties = {
    // Datos ficticios: el repositorio es público.
    "hotclick.legal.titular.nombre=  Persona de Prueba  ",
    "hotclick.legal.titular.cedula=0-0000-0000",
    "hotclick.legal.titular.domicilio="
})
class LegalTitularEndpointTest extends BaseIntegrationTest {

    @Test
    @DisplayName("sin sesión devuelve lo configurado; lo que falta sale vacío")
    void publicoConLoConfigurado() throws Exception {
        mockMvc.perform(get("/api/legal/titular"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.nombre").value("Persona de Prueba"))
            .andExpect(jsonPath("$.data.cedula").value("0-0000-0000"))
            .andExpect(jsonPath("$.data.domicilio").value(""));
    }
}
