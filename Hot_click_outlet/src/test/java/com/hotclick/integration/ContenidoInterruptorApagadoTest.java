package com.hotclick.integration;

import com.hotclick.model.Empresa;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Con hotclick.contenido.enabled apagado (el valor por defecto) TODO el espacio de contenido responde 404. */
@DisplayName("Contenido de tiendas: con el interruptor apagado todo responde 404")
class ContenidoInterruptorApagadoTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    private String tokenVendedor;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        Empresa e = new Empresa();
        e.setNombreEmpresa("Apagado SA");
        e.setSlug("cont-apagado");
        e.setCorreoEmpresa("cont-apagado@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        e = empresaRepository.saveAndFlush(e);
        Usuario dueno = crearUsuario("cont-apagado-dueno@test.cr", "Dueno", rolEmp);
        dueno.setEmpresa(e);
        dueno = usuarioRepository.saveAndFlush(dueno);
        tokenVendedor = tokenPara(dueno, Constants.ROL_EMPRENDEDOR);
    }

    @AfterEach
    void tearDown() {
        usuarioRepository.findAll().stream().filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("vendedor, público, tienda y admin: 404 con el interruptor apagado")
    void todoResponde404() throws Exception {
        String cuerpo = "{\"tipo\":\"USO\",\"titulo\":\"x\"}";
        mockMvc.perform(get("/api/vendedor/contenido").header("Authorization", tokenVendedor)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/vendedor/contenido").header("Authorization", tokenVendedor)
            .contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andExpect(status().isNotFound());
        mockMvc.perform(put("/api/vendedor/contenido/1").header("Authorization", tokenVendedor)
            .contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/vendedor/contenido/1").header("Authorization", tokenVendedor)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/vendedor/contenido/1/publicar").header("Authorization", tokenVendedor)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/vendedor/contenido/imagen").header("Authorization", tokenVendedor)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/vendedor/contenido/video").header("Authorization", tokenVendedor)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/public/contenido")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/public/contenido/1")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/tienda/cont-apagado/contenido")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/admin/contenido").header("Authorization", adminToken)).andExpect(status().isNotFound());
        mockMvc.perform(put("/api/admin/contenido/1/aprobar").header("Authorization", adminToken)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("B6: sin sesión también es 404 (no 401): el filtro del interruptor corre antes que la seguridad")
    void anonimoTambien404() throws Exception {
        mockMvc.perform(get("/api/vendedor/contenido")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/vendedor/contenido/video")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/public/contenido")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/tienda/cont-apagado/contenido")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/vendedor/contenido/")).andExpect(status().isNotFound());
        // Una ruta que no es del contenido sigue protegida como siempre.
        mockMvc.perform(get("/api/vendedor/otra-cosa")).andExpect(status().is4xxClientError());
    }
}
