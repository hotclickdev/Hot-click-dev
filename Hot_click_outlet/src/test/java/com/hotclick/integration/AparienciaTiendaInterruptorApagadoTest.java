package com.hotclick.integration;

import com.hotclick.controller.storefront.StorefrontInfoMapper;
import com.hotclick.model.Empresa;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Con {@code hotclick.tienda.apariencia.enabled=false} (valor por defecto) la apariencia no existe para nadie. */
@TestPropertySource(properties = "hotclick.tienda.apariencia.enabled=false")
@DisplayName("Apariencia de la tienda apagada: GET vacío, escrituras 404 y datos públicos sin cambios")
class AparienciaTiendaInterruptorApagadoTest extends BaseIntegrationTest {

    private static final String RUTA = "/api/empresa/apariencia";

    @Autowired private StorefrontInfoMapper infoMapper;

    @Test
    @DisplayName("El GET y el HEAD también dan 404, con y sin sesión")
    void getVacio() throws Exception {
        mockMvc.perform(get(RUTA).header("Authorization", adminToken)).andExpect(status().isNotFound());
        mockMvc.perform(get(RUTA)).andExpect(status().isNotFound());
        mockMvc.perform(head(RUTA).header("Authorization", adminToken)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("PUT, POST y DELETE dan 404 con sesión, sin sesión y con un cuerpo inválido")
    void escrituras404() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", new byte[] {1});
        mockMvc.perform(put(RUTA).header("Authorization", adminToken)
            .contentType(MediaType.APPLICATION_JSON).content("{\"temaId\":\"cafeteria\"}")).andExpect(status().isNotFound());
        mockMvc.perform(put(RUTA).contentType(MediaType.APPLICATION_JSON).content("{roto")).andExpect(status().isNotFound());
        mockMvc.perform(multipart(RUTA + "/fondo").file(file).header("Authorization", adminToken)).andExpect(status().isNotFound());
        mockMvc.perform(delete(RUTA + "/fondo").header("Authorization", adminToken)).andExpect(status().isNotFound());
        mockMvc.perform(delete(RUTA + "/fondo")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Los datos públicos de la tienda no traen la apariencia, aunque esté guardada")
    void publicoSinCampos() {
        Empresa e = new Empresa();
        e.setId(-1L);
        e.setTemaTienda("cafeteria");
        assertThat(infoMapper.info(e)).doesNotContainKeys("apariencia", "temaId", "fondoUrl", "fondoModo");
    }
}
