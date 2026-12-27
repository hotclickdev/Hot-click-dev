package com.hotclick.integration;

import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Asesor: con hotclick.asesor.habilitado apagado (por defecto) todo responde 404")
class AsesorInterruptorApagadoTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    private String token;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        Empresa e = new Empresa();
        e.setNombreEmpresa("Asesor Off"); e.setSlug("asesor-off"); e.setCorreoEmpresa("asesor-off@test.cr");
        e.setEstadoEmpresa("ACTIVO"); e.setFechaRegistro(LocalDateTime.now());
        e = empresaRepository.saveAndFlush(e);
        Usuario u = crearUsuario("asesor-off@test.cr", "Dueno", rolEmp);
        u.setEmpresa(e);
        u = usuarioRepository.saveAndFlush(u);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(u, e, "PROPIETARIO"));
        token = "Bearer " + jwtUtil.generateToken(u.getCorreo(), u.getId(), Constants.ROL_EMPRENDEDOR, e.getId(), e.getSlug());
    }

    @AfterEach
    void tearDown() {
        miembroEmpresaRepository.deleteAll();
        usuarioRepository.findAll().forEach(u -> { u.setEmpresa(null); u.setEmpresaRegistro(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    @Test
    void todoResponde404ConYSinSesion() throws Exception {
        String cuerpo = "{\"message\":\"hola\"}";
        String soporte = "{\"titulo\":\"t\",\"resumen\":\"r\"}";
        mockMvc.perform(post("/api/negocio/asesor/chat").header("Authorization", token)
            .contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/negocio/asesor/acceso").header("Authorization", token)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/negocio/asesor/soporte/enviar").header("Authorization", token)
            .contentType(MediaType.APPLICATION_JSON).content(soporte)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/negocio/asesor/acceso")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/negocio/asesor/acceso").header("Authorization", userToken)).andExpect(status().isNotFound());
    }
}
