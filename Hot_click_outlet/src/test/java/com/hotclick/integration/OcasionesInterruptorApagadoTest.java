package com.hotclick.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Con {@code hotclick.ocasiones.enabled=false} (valor por defecto en producción) las ocasiones no existen. */
@TestPropertySource(properties = "hotclick.ocasiones.enabled=false")
@DisplayName("Ocasiones apagadas: rutas públicas y de administración dan 404")
class OcasionesInterruptorApagadoTest extends BaseIntegrationTest {

    @Test
    @DisplayName("Los tres GET públicos dan 404 sin token")
    void publicos404() throws Exception {
        mockMvc.perform(get("/api/public/ocasiones")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/public/ocasiones/regalar/productos")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/public/ocasiones/regalar/negocios")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("La administración da 404 al ADMIN, sin efectos")
    void admin404() throws Exception {
        String cuerpo = "{\"slug\":\"nueva\",\"nombreEs\":\"a\",\"nombreEn\":\"b\",\"nombrePt\":\"c\"}";
        mockMvc.perform(get("/api/admin/ocasiones").header("Authorization", adminToken)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/admin/ocasiones").header("Authorization", adminToken)
            .contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andExpect(status().isNotFound());
        mockMvc.perform(put("/api/admin/ocasiones/1").header("Authorization", adminToken)
            .contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andExpect(status().isNotFound());
        mockMvc.perform(put("/api/admin/productos/1/ocasiones").header("Authorization", adminToken)
            .contentType(MediaType.APPLICATION_JSON).content("{\"slugs\":[\"regalar\"]}")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/admin/productos/1/ocasiones").header("Authorization", adminToken))
            .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Sin sesión ni rol de administrador sigue sin entrar (401/403)")
    void adminSinSesion() throws Exception {
        mockMvc.perform(get("/api/admin/ocasiones"))
            .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus()).isIn(401, 403));
        mockMvc.perform(get("/api/admin/ocasiones").header("Authorization", userToken)).andExpect(status().isForbidden());
    }
}
