package com.hotclick.integration;

import com.hotclick.model.Empresa;
import com.hotclick.model.Proveedor;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProveedorRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Los proveedores son del negocio de la sesión. Editar, borrar o ver el historial de costos de uno de otro negocio
 * responde igual que un id que no existe (404, mismo cuerpo); el ADMIN de plataforma conserva su acceso.
 */
@DisplayName("[SEGURIDAD] Proveedores: aislamiento por negocio con respuestas uniformes")
class ProveedorAislamientoNegocioTest extends BaseIntegrationTest {

    private static final String CUERPO = "{\"nombre\":\"Cambiado\",\"contacto\":\"Otro\"}";

    @Autowired private EmpresaRepository   empresaRepository;
    @Autowired private ProveedorRepository proveedorRepository;

    private Proveedor proveedorA;
    private Proveedor proveedorHuerfano;
    private String    tokenDuenoA;
    private String    tokenDuenoB;
    private String    tokenSinNegocio;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        Empresa empresaA = crearEmpresa("ProvIso Alpha");
        Empresa empresaB = crearEmpresa("ProvIso Beta");

        tokenDuenoA = tokenDeDueno("prov-iso-a@test.cr", "Dueno A", rolEmp, empresaA);
        tokenDuenoB = tokenDeDueno("prov-iso-b@test.cr", "Dueno B", rolEmp, empresaB);

        // Vendedor sin negocio: rol EMPRENDEDOR, sin empresa en la base ni en el token.
        Usuario sinNegocio = crearUsuario("prov-iso-sin@test.cr", "Sin Negocio", rolEmp);
        tokenSinNegocio = "Bearer " + jwtUtil.generateToken(
            sinNegocio.getCorreo(), sinNegocio.getId(), Constants.ROL_EMPRENDEDOR);

        proveedorA = crearProveedor("Proveedor de A", empresaA);
        proveedorHuerfano = crearProveedor("Proveedor sin negocio", null);
    }

    @AfterEach
    void tearDown() {
        proveedorRepository.deleteAll();
        usuarioRepository.findAll().stream()
            .filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("PUT, DELETE e historial: otro negocio y un id que no existe dan el mismo 404, con el mismo cuerpo")
    void otroNegocioEInexistente_mismaRespuesta() throws Exception {
        long idInexistente = proveedorA.getId() + 100_000L;

        for (String token : new String[] {tokenDuenoB, tokenSinNegocio}) {
            String putAjeno = cuerpoDe404(editar(proveedorA.getId(), token));
            String putInexistente = cuerpoDe404(editar(idInexistente, token));
            String deleteAjeno = cuerpoDe404(borrar(proveedorA.getId(), token));
            String deleteInexistente = cuerpoDe404(borrar(idInexistente, token));
            String historialAjeno = cuerpoDe404(historial(proveedorA.getId(), token));
            String historialInexistente = cuerpoDe404(historial(idInexistente, token));

            assertThat(putAjeno).isEqualTo(putInexistente).contains("Proveedor no encontrado");
            assertThat(deleteAjeno).isEqualTo(deleteInexistente).isEqualTo(putAjeno);
            assertThat(historialAjeno).isEqualTo(historialInexistente).isEqualTo(putAjeno);
        }
        assertSinCambios(proveedorA, "Proveedor de A");
    }

    @Test
    @DisplayName("Un proveedor sin negocio tampoco lo toca un dueño de negocio (404)")
    void huerfano_duenoNoPuede_404() throws Exception {
        mockMvc.perform(editar(proveedorHuerfano.getId(), tokenDuenoA)).andExpect(status().isNotFound());
        mockMvc.perform(borrar(proveedorHuerfano.getId(), tokenDuenoA)).andExpect(status().isNotFound());
        mockMvc.perform(historial(proveedorHuerfano.getId(), tokenDuenoA)).andExpect(status().isNotFound());

        assertSinCambios(proveedorHuerfano, "Proveedor sin negocio");
    }

    @Test
    @DisplayName("El dueño edita, consulta el historial y borra su proveedor; el ADMIN de plataforma también puede")
    void duenoYAdmin_siguenPudiendo() throws Exception {
        mockMvc.perform(editar(proveedorA.getId(), tokenDuenoA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.nombre").value("Cambiado"));
        mockMvc.perform(historial(proveedorA.getId(), tokenDuenoA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(borrar(proveedorA.getId(), tokenDuenoA)).andExpect(status().isOk());
        assertThat(proveedorRepository.findById(proveedorA.getId())).get()
            .extracting(Proveedor::getEstado).isEqualTo(Constants.ESTADO_INACTIVO);

        mockMvc.perform(editar(proveedorHuerfano.getId(), adminToken)).andExpect(status().isOk());
        mockMvc.perform(historial(proveedorHuerfano.getId(), adminToken)).andExpect(status().isOk());
        mockMvc.perform(borrar(proveedorHuerfano.getId(), adminToken)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("PUT con un dato que no se puede guardar: 400 con mensaje genérico, sin el detalle interno")
    void putInvalido_400SinDetalleInterno() throws Exception {
        String cuerpo = mockMvc.perform(put("/api/proveedores/" + proveedorA.getId())
                .header("Authorization", tokenDuenoA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"contacto\":123}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("No se pudo actualizar el proveedor. Revisá los datos."))
            .andReturn().getResponse().getContentAsString();

        assertThat(cuerpo).doesNotContain("java.lang").doesNotContain("cannot be cast");
        assertSinCambios(proveedorA, "Proveedor de A");
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static MockHttpServletRequestBuilder editar(Long id, String token) {
        return put("/api/proveedores/" + id)
            .header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(CUERPO);
    }

    private static MockHttpServletRequestBuilder borrar(Long id, String token) {
        return delete("/api/proveedores/" + id).header("Authorization", token);
    }

    private static MockHttpServletRequestBuilder historial(Long id, String token) {
        return get("/api/proveedores/" + id + "/historial-costos").header("Authorization", token);
    }

    /** Ejecuta la petición, exige 404 y devuelve el cuerpo sin los campos que cambian en cada respuesta. */
    private String cuerpoDe404(MockHttpServletRequestBuilder peticion) throws Exception {
        String cuerpo = mockMvc.perform(peticion).andExpect(status().isNotFound())
            .andReturn().getResponse().getContentAsString();
        return cuerpo.replaceAll("\"timestamp\"\\s*:\\s*\"[^\"]*\"", "\"timestamp\":\"-\"");
    }

    private void assertSinCambios(Proveedor proveedor, String nombre) {
        assertThat(proveedorRepository.findById(proveedor.getId())).get()
            .extracting(Proveedor::getNombre, Proveedor::getEstado)
            .containsExactly(nombre, Constants.ESTADO_ACTIVO);
    }

    private String tokenDeDueno(String correo, String nombre, Rol rol, Empresa empresa) {
        Usuario dueno = crearUsuario(correo, nombre, rol);
        dueno.setEmpresa(empresa);
        dueno = usuarioRepository.saveAndFlush(dueno);
        return "Bearer " + jwtUtil.generateToken(
            dueno.getCorreo(), dueno.getId(), Constants.ROL_EMPRENDEDOR, empresa.getId(), empresa.getSlug());
    }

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

    private Proveedor crearProveedor(String nombre, Empresa empresa) {
        Proveedor p = new Proveedor();
        p.setNombre(nombre);
        p.setEmpresa(empresa);
        p.setEstado(Constants.ESTADO_ACTIVO);
        return proveedorRepository.saveAndFlush(p);
    }
}
