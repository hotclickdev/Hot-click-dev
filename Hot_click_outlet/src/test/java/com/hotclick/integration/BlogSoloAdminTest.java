package com.hotclick.integration;

import com.hotclick.model.Usuario;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * El blog es contenido global de la plataforma: un vendedor (EMPRENDEDOR) no ve borradores ni crea, edita
 * o borra entradas. El ADMIN sí, y la lectura pública sigue abierta.
 */
@DisplayName("[SEGURIDAD] Blog: solo el ADMIN gestiona entradas")
class BlogSoloAdminTest extends BaseIntegrationTest {

    private String tVendedor;

    @BeforeEach
    void setUp() {
        Usuario vendedor = crearUsuario("blog-vend@test.cr", "Vendedor",
            obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5));
        tVendedor = tokenPara(vendedor, Constants.ROL_EMPRENDEDOR);
    }

    private static final String ENTRADA = "{\"titulo\":\"PRUEBA QA-B\",\"contenido\":\"texto\",\"publicado\":false}";

    @Test
    @DisplayName("vendedor: listar, ver, crear, editar y borrar → 403")
    void vendedorNoGestionaElBlog() throws Exception {
        mockMvc.perform(get("/api/blog").header("Authorization", tVendedor)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/blog/1").header("Authorization", tVendedor)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/blog").header("Authorization", tVendedor)
            .contentType(MediaType.APPLICATION_JSON).content(ENTRADA)).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/blog/1").header("Authorization", tVendedor)
            .contentType(MediaType.APPLICATION_JSON).content(ENTRADA)).andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/blog/1").header("Authorization", tVendedor)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("ADMIN lista todas (200) y la lectura pública sigue abierta")
    void adminYPublicoSiguen() throws Exception {
        mockMvc.perform(get("/api/blog").header("Authorization", adminToken)).andExpect(status().isOk());
        mockMvc.perform(get("/api/blog/publico")).andExpect(status().isOk());
    }
}
