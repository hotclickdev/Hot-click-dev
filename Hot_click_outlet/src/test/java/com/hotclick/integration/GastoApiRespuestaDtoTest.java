package com.hotclick.integration;

import com.hotclick.model.Empresa;
import com.hotclick.model.Gasto;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.GastoRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regresión H-33 / B-01: {@code GET /api/gastos} respondía 500 en cuanto el negocio tenía un gasto con
 * quien lo registró ({@code Gasto.usuario} es LAZY y {@code spring.jpa.open-in-view=false}), y el POST
 * devolvía la entidad {@code Usuario} completa (identificación, notas internas, correo…).
 * Ahora las tres operaciones (GET, POST, PUT) responden con un DTO que solo trae el nombre de quien registró.
 */
@DisplayName("[REGRESION H-33] /api/gastos responde con DTO, sin 500 y sin exponer Usuario")
class GastoApiRespuestaDtoTest extends BaseIntegrationTest {

    private static final String NOTA_INTERNA = "NOTA-INTERNA-NO-DEBE-SALIR";

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private GastoRepository   gastoRepository;

    private Empresa empresa;
    private Usuario dueno;
    private String  token;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);

        Empresa e = new Empresa();
        e.setNombreEmpresa("Gasto DTO");
        String slug = "gasto-dto-" + System.nanoTime();
        e.setSlug(slug);
        e.setCorreoEmpresa("gasto-dto@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(e);

        dueno = crearUsuario("gasto-dto-dueno@test.cr", "Duena", rolEmp);
        dueno.setEmpresa(empresa);
        dueno.setNotasInternas(NOTA_INTERNA);
        dueno = usuarioRepository.saveAndFlush(dueno);

        token = "Bearer " + jwtUtil.generateToken(
            dueno.getCorreo(), dueno.getId(), Constants.ROL_EMPRENDEDOR, empresa.getId(), empresa.getSlug());
    }

    @AfterEach
    void tearDown() {
        gastoRepository.deleteAll();
        usuarioRepository.findAll().stream()
            .filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    private Gasto gastoDelDueno(String concepto) {
        Gasto g = new Gasto();
        g.setConcepto(concepto);
        g.setMonto(12500);
        g.setCategoria("Insumos");
        g.setNotas("pagado en efectivo");
        g.setEmpresa(empresa);
        g.setUsuario(dueno);
        return gastoRepository.saveAndFlush(g);
    }

    private static void sinDatosDelUsuario(String cuerpo, Usuario u) {
        assertThat(cuerpo)
            .doesNotContain(NOTA_INTERNA)
            .doesNotContain(u.getIdentificacion())
            .doesNotContain(u.getCorreo())
            .doesNotContain(u.getTelefono())
            .doesNotContain("\"usuario\"")
            .doesNotContain("clerkUserId")
            .doesNotContain("intentosFallidos");
    }

    @Test
    @DisplayName("GET con un gasto registrado por un usuario → 200 y solo el nombre de quien lo registró")
    void listarConGastoConUsuarioResponde200() throws Exception {
        gastoDelDueno("Compra de bolsas");

        MvcResult r = mockMvc.perform(get("/api/gastos").header("Authorization", token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].concepto").value("Compra de bolsas"))
            .andExpect(jsonPath("$.data[0].monto").value(12500))
            .andExpect(jsonPath("$.data[0].categoria").value("Insumos"))
            .andExpect(jsonPath("$.data[0].notas").value("pagado en efectivo"))
            .andExpect(jsonPath("$.data[0].fecha").exists())
            .andExpect(jsonPath("$.data[0].registradoPor").value("Duena Test"))
            .andReturn();

        sinDatosDelUsuario(r.getResponse().getContentAsString(), dueno);
    }

    @Test
    @DisplayName("GET sin gastos → 200 con lista vacía (no cambia)")
    void listarVacioResponde200() throws Exception {
        mockMvc.perform(get("/api/gastos").header("Authorization", token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    @DisplayName("POST crea el gasto y responde un DTO sin la entidad Usuario; luego el GET lo lista")
    void crearResponde200SinExponerUsuarioYLuegoListar() throws Exception {
        MvcResult creado = mockMvc.perform(post("/api/gastos")
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"concepto\":\"Alquiler\",\"monto\":90000,\"categoria\":\"Fijos\",\"fecha\":\"2026-12-01\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.id").exists())
            .andExpect(jsonPath("$.data.concepto").value("Alquiler"))
            .andExpect(jsonPath("$.data.monto").value(90000))
            .andExpect(jsonPath("$.data.registradoPor").value("Duena Test"))
            .andReturn();
        sinDatosDelUsuario(creado.getResponse().getContentAsString(), dueno);

        MvcResult lista = mockMvc.perform(get("/api/gastos").header("Authorization", token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].concepto").value("Alquiler"))
            .andExpect(jsonPath("$.data[0].registradoPor").value("Duena Test"))
            .andReturn();
        sinDatosDelUsuario(lista.getResponse().getContentAsString(), dueno);
    }

    @Test
    @DisplayName("PUT de un gasto con usuario → 200 y DTO (la relación LAZY tampoco rompe la respuesta)")
    void actualizarResponde200ConDto() throws Exception {
        Gasto g = gastoDelDueno("Servicios");

        MvcResult r = mockMvc.perform(put("/api/gastos/" + g.getId())
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"concepto\":\"Servicios (luz)\",\"monto\":30000}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.concepto").value("Servicios (luz)"))
            .andExpect(jsonPath("$.data.monto").value(30000))
            .andExpect(jsonPath("$.data.registradoPor").value("Duena Test"))
            .andReturn();
        sinDatosDelUsuario(r.getResponse().getContentAsString(), dueno);
    }
}
