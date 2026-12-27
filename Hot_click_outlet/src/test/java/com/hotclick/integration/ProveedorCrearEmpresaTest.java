package com.hotclick.integration;

import com.hotclick.exception.EmpresaRequeridaException;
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

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Un proveedor siempre es del negocio de la sesión (hallazgo P3-13): una cuenta sin negocio no puede crearlos
 * (antes se guardaban sin dueño y respondían 200) y el negocio sale de la sesión, nunca del cuerpo.
 */
@DisplayName("[SEGURIDAD] Proveedores: crear exige el negocio de la sesión")
class ProveedorCrearEmpresaTest extends BaseIntegrationTest {

    private static final String CUERPO = "{\"nombre\":\"Distribuidora Sur\",\"contacto\":\"Ana\"}";

    @Autowired private EmpresaRepository   empresaRepository;
    @Autowired private ProveedorRepository proveedorRepository;

    private Empresa empresaA;
    private Empresa empresaB;
    private String  tokenDuenoA;
    private String  tokenSinNegocio;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        empresaA = crearEmpresa("Prov Alpha");
        empresaB = crearEmpresa("Prov Beta");

        Usuario duenoA = crearUsuario("prov-crear-a@test.cr", "Dueno A", rolEmp);
        duenoA.setEmpresa(empresaA);
        duenoA = usuarioRepository.saveAndFlush(duenoA);
        tokenDuenoA = "Bearer " + jwtUtil.generateToken(
            duenoA.getCorreo(), duenoA.getId(), Constants.ROL_EMPRENDEDOR, empresaA.getId(), empresaA.getSlug());

        // Vendedor sin negocio: rol EMPRENDEDOR, sin empresa en la base ni en el token.
        Usuario sinNegocio = crearUsuario("prov-crear-sin@test.cr", "Sin Negocio", rolEmp);
        tokenSinNegocio = "Bearer " + jwtUtil.generateToken(
            sinNegocio.getCorreo(), sinNegocio.getId(), Constants.ROL_EMPRENDEDOR);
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
    @DisplayName("Sin negocio: POST no crea proveedores sin dueño → 403 EMPRESA_REQUERIDA y nada guardado")
    void sinNegocio_crear_403() throws Exception {
        long antes = proveedorRepository.count();

        mockMvc.perform(post("/api/proveedores").header("Authorization", tokenSinNegocio)
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.data.codigo").value(EmpresaRequeridaException.CODIGO));

        assertThat(proveedorRepository.count()).isEqualTo(antes);
    }

    @Test
    @DisplayName("ADMIN de plataforma sin negocio: tampoco crea proveedores huérfanos (403 EMPRESA_REQUERIDA)")
    void adminSinNegocio_crear_403() throws Exception {
        long antes = proveedorRepository.count();

        mockMvc.perform(post("/api/proveedores").header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.data.codigo").value(EmpresaRequeridaException.CODIGO));

        assertThat(proveedorRepository.count()).isEqualTo(antes);
    }

    @Test
    @DisplayName("El dueño crea el proveedor en su negocio: 200 y queda con la empresa de la sesión")
    void dueno_crea_conSuEmpresa() throws Exception {
        mockMvc.perform(post("/api/proveedores").header("Authorization", tokenDuenoA)
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.nombre").value("Distribuidora Sur"));

        assertThat(proveedorRepository.findByEmpresa_IdAndEstadoOrderByNombreAsc(empresaA.getId(), Constants.ESTADO_ACTIVO))
            .singleElement().satisfies(p -> assertThat(p.getNombre()).isEqualTo("Distribuidora Sur"));
        assertThat(proveedorRepository.findByEmpresa_IdAndEstadoOrderByNombreAsc(empresaB.getId(), Constants.ESTADO_ACTIVO))
            .isEmpty();
    }

    @Test
    @DisplayName("Un empresaId o empresa de otro negocio en el cuerpo se ignora: el proveedor es del negocio de la sesión")
    void empresaDeOtroEnElCuerpo_seIgnora() throws Exception {
        String cuerpo = "{\"nombre\":\"Intruso\",\"empresaId\":" + empresaB.getId()
            + ",\"empresa\":{\"id\":" + empresaB.getId() + "},\"id\":999999}";

        mockMvc.perform(post("/api/proveedores").header("Authorization", tokenDuenoA)
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo))
            .andExpect(status().isOk());

        Proveedor creado = proveedorRepository.findAll().stream()
            .filter(p -> "Intruso".equals(p.getNombre())).findFirst().orElseThrow();
        assertThat(creado.getId()).isNotEqualTo(999999L);
        assertThat(proveedorRepository.findByEmpresa_IdAndEstadoOrderByNombreAsc(empresaA.getId(), Constants.ESTADO_ACTIVO))
            .extracting(Proveedor::getNombre).containsExactly("Intruso");
        assertThat(proveedorRepository.findByEmpresa_IdAndEstadoOrderByNombreAsc(empresaB.getId(), Constants.ESTADO_ACTIVO))
            .isEmpty();
    }

    @Test
    @DisplayName("Sin nombre sigue siendo 400 (no cambia)")
    void sinNombre_400() throws Exception {
        mockMvc.perform(post("/api/proveedores").header("Authorization", tokenDuenoA)
                .contentType(MediaType.APPLICATION_JSON).content("{\"contacto\":\"Ana\"}"))
            .andExpect(status().isBadRequest());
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
}
