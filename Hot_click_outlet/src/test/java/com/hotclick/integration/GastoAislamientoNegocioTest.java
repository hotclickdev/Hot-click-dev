package com.hotclick.integration;

import com.hotclick.dto.GastoDTO;
import com.hotclick.exception.EmpresaRequeridaException;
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

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Los gastos son del negocio de la sesión. Una cuenta de vendedor SIN negocio no puede crear, editar ni borrar
 * gastos (antes la comprobación se saltaba cuando la cuenta no tenía empresa); otro negocio tampoco; el ADMIN de
 * plataforma conserva su acceso para editar y borrar.
 */
@DisplayName("[SEGURIDAD] Gastos: aislamiento por negocio, incluida la cuenta sin negocio")
class GastoAislamientoNegocioTest extends BaseIntegrationTest {

    private static final String CUERPO = "{\"concepto\":\"Cambiado\",\"monto\":1}";

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private GastoRepository   gastoRepository;

    private Empresa empresaA;
    private Empresa empresaB;
    private Gasto   gastoA;
    private Gasto   gastoHuerfano;
    private String  tokenDuenoA;
    private String  tokenDuenoB;
    private String  tokenSinNegocio;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        empresaA = crearEmpresa("Gasto Alpha");
        empresaB = crearEmpresa("Gasto Beta");

        Usuario duenoA = crearUsuario("gasto-iso-a@test.cr", "Dueno A", rolEmp);
        duenoA.setEmpresa(empresaA);
        duenoA = usuarioRepository.saveAndFlush(duenoA);
        tokenDuenoA = "Bearer " + jwtUtil.generateToken(
            duenoA.getCorreo(), duenoA.getId(), Constants.ROL_EMPRENDEDOR, empresaA.getId(), empresaA.getSlug());

        Usuario duenoB = crearUsuario("gasto-iso-b@test.cr", "Dueno B", rolEmp);
        duenoB.setEmpresa(empresaB);
        duenoB = usuarioRepository.saveAndFlush(duenoB);
        tokenDuenoB = "Bearer " + jwtUtil.generateToken(
            duenoB.getCorreo(), duenoB.getId(), Constants.ROL_EMPRENDEDOR, empresaB.getId(), empresaB.getSlug());

        // Vendedor sin negocio: rol EMPRENDEDOR, sin empresa en la base ni en el token.
        Usuario sinNegocio = crearUsuario("gasto-iso-sin@test.cr", "Sin Negocio", rolEmp);
        tokenSinNegocio = "Bearer " + jwtUtil.generateToken(
            sinNegocio.getCorreo(), sinNegocio.getId(), Constants.ROL_EMPRENDEDOR);

        gastoA = crearGasto("Gasto de A", empresaA);
        gastoHuerfano = crearGasto("Gasto sin negocio", null);
    }

    @AfterEach
    void tearDown() {
        gastoRepository.deleteAll();
        usuarioRepository.findAll().stream()
            .filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    // ── Cuenta sin negocio ────────────────────────────────────────────────────

    @Test
    @DisplayName("Sin negocio: PUT del gasto de otro negocio → 404 y el gasto no cambia")
    void sinNegocio_editarGastoAjeno_403() throws Exception {
        mockMvc.perform(put("/api/gastos/" + gastoA.getId())
                .header("Authorization", tokenSinNegocio).contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isNotFound());

        assertThat(gastoRepository.findById(gastoA.getId())).get()
            .extracting(Gasto::getConcepto, Gasto::getMonto).containsExactly("Gasto de A", 10000);
    }

    @Test
    @DisplayName("Sin negocio: DELETE del gasto de otro negocio → 404 y el gasto sigue ahí")
    void sinNegocio_borrarGastoAjeno_403() throws Exception {
        mockMvc.perform(delete("/api/gastos/" + gastoA.getId()).header("Authorization", tokenSinNegocio))
            .andExpect(status().isNotFound());

        assertThat(gastoRepository.existsById(gastoA.getId())).isTrue();
    }

    @Test
    @DisplayName("Sin negocio: un gasto huérfano (sin negocio) tampoco se edita ni se borra (404)")
    void sinNegocio_gastoHuerfano_403() throws Exception {
        mockMvc.perform(put("/api/gastos/" + gastoHuerfano.getId())
                .header("Authorization", tokenSinNegocio).contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/gastos/" + gastoHuerfano.getId()).header("Authorization", tokenSinNegocio))
            .andExpect(status().isNotFound());

        assertThat(gastoRepository.findById(gastoHuerfano.getId())).get()
            .extracting(Gasto::getConcepto).isEqualTo("Gasto sin negocio");
    }

    @Test
    @DisplayName("Sin negocio: POST no crea gastos huérfanos → 403 EMPRESA_REQUERIDA")
    void sinNegocio_crear_403() throws Exception {
        long antes = gastoRepository.count();

        mockMvc.perform(post("/api/gastos")
                .header("Authorization", tokenSinNegocio).contentType(MediaType.APPLICATION_JSON)
                .content("{\"concepto\":\"Alquiler\",\"monto\":90000}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.data.codigo").value(EmpresaRequeridaException.CODIGO));

        assertThat(gastoRepository.count()).isEqualTo(antes);
    }

    // ── Otro negocio ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("Otro negocio: PUT y DELETE del gasto de A con la sesión de B → 404 y nada cambia")
    void otroNegocio_404() throws Exception {
        mockMvc.perform(put("/api/gastos/" + gastoA.getId())
                .header("Authorization", tokenDuenoB).contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/gastos/" + gastoA.getId()).header("Authorization", tokenDuenoB))
            .andExpect(status().isNotFound());

        assertThat(gastoRepository.findById(gastoA.getId())).get()
            .extracting(Gasto::getConcepto, Gasto::getMonto).containsExactly("Gasto de A", 10000);
    }

    @Test
    @DisplayName("Respuesta uniforme: el gasto de otro negocio y un id que no existe dan el mismo 404, con el mismo cuerpo")
    void otroNegocioYInexistente_mismaRespuesta() throws Exception {
        long idInexistente = gastoA.getId() + 100_000L;

        for (String token : new String[] {tokenDuenoB, tokenSinNegocio}) {
            String putAjeno = cuerpoDe(put("/api/gastos/" + gastoA.getId())
                .header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(CUERPO));
            String putInexistente = cuerpoDe(put("/api/gastos/" + idInexistente)
                .header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(CUERPO));
            String deleteAjeno = cuerpoDe(delete("/api/gastos/" + gastoA.getId()).header("Authorization", token));
            String deleteInexistente = cuerpoDe(delete("/api/gastos/" + idInexistente).header("Authorization", token));

            assertThat(putAjeno).isEqualTo(putInexistente);
            assertThat(deleteAjeno).isEqualTo(deleteInexistente);
            assertThat(putAjeno).isEqualTo(deleteAjeno).contains("Gasto no encontrado");
        }
    }

    /** Ejecuta la petición, exige 404 y devuelve el cuerpo sin los campos que cambian en cada respuesta. */
    private String cuerpoDe(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder peticion) throws Exception {
        String cuerpo = mockMvc.perform(peticion).andExpect(status().isNotFound())
            .andReturn().getResponse().getContentAsString();
        return cuerpo.replaceAll("\"timestamp\"\\s*:\\s*\"[^\"]*\"", "\"timestamp\":\"-\"");
    }

    // ── Gastos sin negocio que ya existen en los datos ────────────────────────

    @Test
    @DisplayName("Con un gasto sin negocio en la base, el listado del negocio responde 200 sin él y nada falla")
    void gastoHuerfano_noRompeElListado() throws Exception {
        mockMvc.perform(get("/api/gastos").header("Authorization", tokenDuenoA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].concepto").value("Gasto de A"));
        mockMvc.perform(get("/api/gastos").header("Authorization", tokenDuenoB))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(0));

        // El DTO tampoco falla con un gasto sin negocio ni usuario.
        GastoDTO dto = GastoDTO.desde(gastoRepository.findConUsuarioById(gastoHuerfano.getId()).orElseThrow());
        assertThat(dto.concepto()).isEqualTo("Gasto sin negocio");
        assertThat(dto.registradoPor()).isNull();

        // Un dueño de negocio no lo toca (404) y sigue intacto; solo el ADMIN de plataforma.
        mockMvc.perform(put("/api/gastos/" + gastoHuerfano.getId())
                .header("Authorization", tokenDuenoA).contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isNotFound());
        assertThat(gastoRepository.findById(gastoHuerfano.getId())).get()
            .extracting(Gasto::getConcepto).isEqualTo("Gasto sin negocio");
    }

    // ── Controles positivos ───────────────────────────────────────────────────

    @Test
    @DisplayName("El dueño edita y crea gastos de su negocio; el ADMIN de plataforma sigue pudiendo editar y borrar")
    void duenoYAdmin_siguenPudiendo() throws Exception {
        mockMvc.perform(put("/api/gastos/" + gastoA.getId())
                .header("Authorization", tokenDuenoA).contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.concepto").value("Cambiado"));

        mockMvc.perform(post("/api/gastos")
                .header("Authorization", tokenDuenoA).contentType(MediaType.APPLICATION_JSON)
                .content("{\"concepto\":\"Alquiler\",\"monto\":90000}"))
            .andExpect(status().isOk());
        assertThat(gastoRepository.findAll()).filteredOn(g -> "Alquiler".equals(g.getConcepto()))
            .singleElement().satisfies(g -> assertThat(g.getEmpresa().getId()).isEqualTo(empresaA.getId()));

        mockMvc.perform(put("/api/gastos/" + gastoHuerfano.getId())
                .header("Authorization", adminToken).contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isOk());
        mockMvc.perform(delete("/api/gastos/" + gastoHuerfano.getId()).header("Authorization", adminToken))
            .andExpect(status().isOk());
        assertThat(gastoRepository.existsById(gastoHuerfano.getId())).isFalse();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private Empresa crearEmpresa(String nombre) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(nombre);
        String slug = nombre.toLowerCase().replace(' ', '-') + "-" + System.nanoTime();
        e.setSlug(slug);
        e.setCorreoEmpresa(slug.substring(0, Math.min(slug.length(), 30)) + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    private Gasto crearGasto(String concepto, Empresa empresa) {
        Gasto g = new Gasto();
        g.setConcepto(concepto);
        g.setMonto(10000);
        g.setEmpresa(empresa);
        return gastoRepository.saveAndFlush(g);
    }
}
