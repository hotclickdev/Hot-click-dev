package com.hotclick.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Encargos desde la foto: apagados por defecto")
class EncargoFotoApagadoTest extends BaseIntegrationTest {

    @Test
    @DisplayName("Sin configurar nada, crear y la bandeja responden 404")
    void apagadoPorDefecto() throws Exception {
        mockMvc.perform(post("/api/public/encargos-foto").contentType(MediaType.APPLICATION_JSON)
                .content("{\"descripcion\":\"Silla verde\",\"correo\":\"a@b.cr\",\"aceptaPrivacidad\":true}"))
            .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/admin/encargos-foto").header("Authorization", adminToken))
            .andExpect(status().isNotFound());
    }
}
