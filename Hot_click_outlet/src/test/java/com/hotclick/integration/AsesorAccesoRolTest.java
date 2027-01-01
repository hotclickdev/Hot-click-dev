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
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = "hotclick.asesor.habilitado=true")
@DisplayName("Asesor: acceso por rol de equipo (filtro de seguridad real)")
class AsesorAccesoRolTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    private Empresa emp, otra;
    private String tDueno, tEditor, tLector, tCajero, tOtroDueno;

    @BeforeEach
    void setUp() {
        emp = empresa("asesor-a");
        otra = empresa("asesor-b");
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        tDueno = token(miembro("as-dueno@test.cr", "PROPIETARIO", rolEmp, emp), emp);
        tEditor = token(miembro("as-editor@test.cr", "EDITOR", rolEmp, emp), emp);
        tLector = token(miembro("as-lector@test.cr", "LECTOR", rolEmp, emp), emp);
        tCajero = token(miembro("as-cajero@test.cr", "CAJERO", rolEmp, emp), emp);
        tOtroDueno = token(miembro("as-dueno-b@test.cr", "PROPIETARIO", rolEmp, otra), otra);
    }

    @AfterEach
    void tearDown() {
        miembroEmpresaRepository.deleteAll();
        usuarioRepository.findAll().forEach(u -> { u.setEmpresa(null); u.setEmpresaRegistro(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    private Empresa empresa(String slug) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(slug); e.setNombreComercial(slug); e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr"); e.setEstadoEmpresa("ACTIVO"); e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    private Usuario miembro(String correo, String rolEquipo, Rol rol, Empresa e) {
        Usuario u = crearUsuario(correo, rolEquipo, rol);
        u.setEmpresa(e);
        u = usuarioRepository.saveAndFlush(u);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(u, e, rolEquipo));
        return u;
    }

    private String token(Usuario u, Empresa e) {
        return "Bearer " + jwtUtil.generateToken(u.getCorreo(), u.getId(), Constants.ROL_EMPRENDEDOR, e.getId(), e.getSlug());
    }

    @Test
    void sinSesionYCompradorNoEntran() throws Exception {
        assertThat(mockMvc.perform(get("/api/negocio/asesor/acceso")).andReturn().getResponse().getStatus()).isIn(401, 403);
        mockMvc.perform(get("/api/negocio/asesor/acceso").header("Authorization", userToken)).andExpect(status().isForbidden());
        // El ADMIN de plataforma tampoco usa el Asesor de un negocio.
        mockMvc.perform(get("/api/negocio/asesor/acceso").header("Authorization", adminToken)).andExpect(status().isForbidden());
    }

    @Test
    void capacidadesSegunElRol() throws Exception {
        mockMvc.perform(get("/api/negocio/asesor/acceso").header("Authorization", tDueno))
            .andExpect(status().isOk()).andExpect(jsonPath("$.rol").value("PROPIETARIO"))
            .andExpect(jsonPath("$.capacidades", org.hamcrest.Matchers.hasItem("reportes.costos")));
        mockMvc.perform(get("/api/negocio/asesor/acceso").header("Authorization", tEditor))
            .andExpect(status().isOk()).andExpect(jsonPath("$.rol").value("EDITOR"))
            .andExpect(jsonPath("$.capacidades", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("reportes.costos"))))
            .andExpect(jsonPath("$.pantallas", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("plan"))));
        mockMvc.perform(get("/api/negocio/asesor/acceso").header("Authorization", tLector))
            .andExpect(status().isOk()).andExpect(jsonPath("$.rol").value("LECTOR"))
            .andExpect(jsonPath("$.capacidades", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("editar"))));
        mockMvc.perform(get("/api/negocio/asesor/acceso").header("Authorization", tCajero))
            .andExpect(status().isOk()).andExpect(jsonPath("$.rol").value("CAJERO"))
            .andExpect(jsonPath("$.pantallas", org.hamcrest.Matchers.contains("pos", "ayuda")));
    }

    @Test
    void lectorYCajeroPuedenPreguntarYEscalarAunqueSeanPost() throws Exception {
        for (String t : new String[]{tDueno, tEditor, tLector, tCajero}) {
            int st = mockMvc.perform(post("/api/negocio/asesor/chat").header("Authorization", t)
                .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"hola\"}")).andReturn().getResponse().getStatus();
            assertThat(st).as("chat").isEqualTo(200);
            int vp = mockMvc.perform(post("/api/negocio/asesor/soporte/vista-previa").header("Authorization", t)
                .contentType(MediaType.APPLICATION_JSON).content("{\"titulo\":\"t\",\"resumen\":\"mi clave: abc12345\"}"))
                .andReturn().getResponse().getStatus();
            assertThat(vp).as("vista previa").isEqualTo(200);
        }
    }

    @Test
    void elNegocioSalePorLaSesionNoPorElCuerpo() throws Exception {
        // El dueño del otro negocio solo ve su propio rol y sus pantallas; un campo empresaId en el cuerpo no cambia nada.
        mockMvc.perform(post("/api/negocio/asesor/soporte/vista-previa").header("Authorization", tOtroDueno)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"titulo\":\"t\",\"resumen\":\"r\",\"empresaId\":" + emp.getId() + "}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.contexto", org.hamcrest.Matchers.containsString(otra.getSlug())));
    }
}
