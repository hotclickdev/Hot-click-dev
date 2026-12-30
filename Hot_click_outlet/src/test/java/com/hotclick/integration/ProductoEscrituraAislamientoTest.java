package com.hotclick.integration;

import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * [CRÍTICO] BAJO área 2 — escritura de productos con 404 uniforme.
 * toggleCarrusel, toggleVisibleCatalogo y aplicarOferta deben responder el mismo 404
 * "Producto no encontrado" para un id de otra empresa que para un id inexistente:
 * la respuesta no confirma que el id existe. toggleDestacado ya lo hacía y sirve de contrato.
 */
@DisplayName("[CRÍTICO] Productos: 404 uniforme ajeno vs inexistente en escrituras")
class ProductoEscrituraAislamientoTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository  empresaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private BodegaRepository   bodegaRepository;
    @Autowired private CategoriaRepository categoriaRepository;

    private static final Long ID_INEXISTENTE = 999_999_999L;

    private Empresa empresaA;
    private Empresa empresaB;
    private String  tokenEmpA;
    private String  tImpEscritura;
    private Categoria categoria;
    private Producto productoA;
    private Producto productoB;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);

        empresaA = crearEmpresa("Escritura Aisl A", "esc-aisl-a", "esc-aisl-a@test.cr");
        empresaB = crearEmpresa("Escritura Aisl B", "esc-aisl-b", "esc-aisl-b@test.cr");

        Usuario emprendedorA = crearUsuario("esc-aisl-empr@test.cr", "Empr Aisl", rolEmp);
        emprendedorA.setEmpresa(empresaA);
        emprendedorA = usuarioRepository.saveAndFlush(emprendedorA);
        tokenEmpA = "Bearer " + jwtUtil.generateToken(
            emprendedorA.getCorreo(), emprendedorA.getId(), Constants.ROL_EMPRENDEDOR);

        // Soporte ADMIN impersonando empresaA: pasa el @PreAuthorize('ADMIN') de carrusel/destacado
        // y el guard de tenant aplica (otra empresa → TenantAccessDenied dentro del handler).
        String lectura = jwtUtil.generateImpersonationToken(adminUser.getCorreo(), adminUser.getId(),
            Constants.ROL_ADMIN, empresaA.getId(), empresaA.getSlug(), adminUser.getId(), adminUser.getCorreo());
        tImpEscritura = "Bearer " + jwtUtil.generateImpersonationWriteToken(lectura, "QA productos aislamiento escritura");

        categoria = new Categoria();
        categoria.setNombreCategoria("Escritura-Aisl-Cat");
        categoria.setEstado(Constants.ESTADO_ACTIVO);
        categoria.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(categoria);

        Bodega bodegaA = new Bodega();
        bodegaA.setNombreBodega("Bodega Aisl A");
        bodegaA.setDireccionExacta("Calle Test 1");
        bodegaA.setTelefono("00000006");
        bodegaA.setHorarioApertura(java.time.LocalTime.of(8, 0));
        bodegaA.setHorarioCierre(java.time.LocalTime.of(18, 0));
        bodegaA.setAdminCliente(adminUser);
        bodegaA.setEmpresa(empresaA);
        bodegaA.setEstado(Constants.ESTADO_ACTIVO);
        bodegaA = bodegaRepository.saveAndFlush(bodegaA);

        productoA = crearProducto("Aisl Zapato A", "SKU-AISL-A", empresaA, bodegaA);
        productoB = crearProducto("Aisl Silla B",  "SKU-AISL-B", empresaB, bodegaA);
    }

    @AfterEach
    void tearDown() {
        productoRepository.deleteAll();
        categoriaRepository.deleteAll();
        bodegaRepository.deleteAll();
        usuarioRepository.findAll().stream()
            .filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    // ── EmprendedorA (tenant) — visibilidad y oferta: ajeno = inexistente = 404 ──

    @Test
    @DisplayName("visibilidad-catalogo: id ajeno e inexistente dan el mismo 404 'Producto no encontrado'")
    void visibilidadCatalogo_ajeno_mismo404_que_inexistente() throws Exception {
        mismaRespuestaNegada("/api/productos/" + productoB.getId() + "/visibilidad-catalogo",
            "/api/productos/" + ID_INEXISTENTE + "/visibilidad-catalogo",
            "{\"visibleCatalogo\":false}", tokenEmpA);
    }

    @Test
    @DisplayName("oferta: id ajeno e inexistente dan el mismo 404 'Producto no encontrado'")
    void oferta_ajeno_mismo404_que_inexistente() throws Exception {
        mismaRespuestaNegada("/api/productos/" + productoB.getId() + "/oferta",
            "/api/productos/" + ID_INEXISTENTE + "/oferta",
            "{\"enOferta\":false}", tokenEmpA);
    }

    // ── Soporte impersonando empresaA — carrusel y destacado (gate ADMIN) ────────

    @Test
    @DisplayName("carrusel en impersonación: id ajeno e inexistente dan el mismo 404 'Producto no encontrado'")
    void carrusel_ajeno_mismo404_que_inexistente() throws Exception {
        mismaRespuestaNegada("/api/productos/" + productoB.getId() + "/carrusel",
            "/api/productos/" + ID_INEXISTENTE + "/carrusel",
            "{\"enCarrusel\":true,\"orden\":1}", tImpEscritura);
    }

    @Test
    @DisplayName("destacado en impersonación: id ajeno e inexistente dan el mismo 404 (contrato ya vigente)")
    void destacado_ajeno_mismo404_que_inexistente() throws Exception {
        mismaRespuestaNegada("/api/productos/" + productoB.getId() + "/destacado",
            "/api/productos/" + ID_INEXISTENTE + "/destacado",
            "{\"destacado\":true}", tImpEscritura);
    }

    @Test
    @DisplayName("Control positivo: el mismo token de soporte en su empresa impersonada sí puede togglear carrusel → 200")
    void carrusel_impersonacion_empresaPropia_200() throws Exception {
        mockMvc.perform(patch("/api/productos/" + productoA.getId() + "/carrusel")
                .header("Authorization", tImpEscritura)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enCarrusel\":true,\"orden\":1}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────────

    /** El 404 del id ajeno debe ser idéntico (estado y cuerpo) al del id inexistente y no confirmar existencia. */
    private void mismaRespuestaNegada(String rutaAjena, String rutaInexistente, String body, String token)
            throws Exception {
        MvcResult ajeno = mockMvc.perform(patch(rutaAjena)
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.message").value("Producto no encontrado"))
            .andReturn();
        MvcResult inexistente = mockMvc.perform(patch(rutaInexistente)
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.message").value("Producto no encontrado"))
            .andReturn();
        assertThat(inexistente.getResponse().getStatus())
            .as("mismo estado para ajeno e inexistente").isEqualTo(ajeno.getResponse().getStatus());
        assertThat(sinTimestamp(inexistente))
            .as("mismo cuerpo para ajeno e inexistente (no confirma que el id existe)")
            .isEqualTo(sinTimestamp(ajeno));
    }

    private static String sinTimestamp(MvcResult r) {
        return new String(r.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8)
            .replaceAll("\"timestamp\":\"[^\"]*\"", "");
    }

    private Empresa crearEmpresa(String nombre, String slug, String correo) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(nombre);
        e.setSlug(slug);
        e.setCorreoEmpresa(correo);
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    private Producto crearProducto(String nombre, String sku, Empresa empresa, Bodega bodega) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku(sku);
        p.setPrecioVenta(10000);
        p.setPrecioCompra(7000);
        p.setStockActual(10);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }
}
