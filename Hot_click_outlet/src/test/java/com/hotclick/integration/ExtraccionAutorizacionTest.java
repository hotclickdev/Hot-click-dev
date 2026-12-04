package com.hotclick.integration;

import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Hallazgo 4 (auditoría 2026-12-01): {@code /api/extraccion/*} exige ADMIN o EMPRENDEDOR y filtra el
 * producto por la empresa de la sesión. Un producto de otra tienda → 404 sin tocar precios ni IA.
 */
@DisplayName("Hallazgo 4 | /api/extraccion: rol y empresa de la sesión")
class ExtraccionAutorizacionTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private PrecioSugeridoRepository precioSugeridoRepository;

    private String tokenEmpA;
    private String tokenEmpSinEmpresa;
    private Producto productoA;
    private Producto productoB;
    private Categoria categoria;
    private Bodega bodega;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        Empresa empresaA = crearEmpresa("Extr A", "extr-a", "extr-a@test.cr");
        Empresa empresaB = crearEmpresa("Extr B", "extr-b", "extr-b@test.cr");

        Usuario empA = crearUsuario("extr-emp-a@test.cr", "Emp A", rolEmp);
        empA.setEmpresa(empresaA);
        usuarioRepository.saveAndFlush(empA);
        tokenEmpA = tokenPara(empA, Constants.ROL_EMPRENDEDOR);

        Usuario empSinEmpresa = crearUsuario("extr-emp-x@test.cr", "Emp X", rolEmp);
        tokenEmpSinEmpresa = tokenPara(empSinEmpresa, Constants.ROL_EMPRENDEDOR);

        categoria = categoriaRepository.findAll().stream().findFirst().orElseGet(() -> {
            Categoria c = new Categoria();
            c.setNombreCategoria("Extr-Cat");
            c.setEstado(Constants.ESTADO_ACTIVO);
            c.setAdminCliente(adminUser);
            return categoriaRepository.saveAndFlush(c);
        });
        bodega = crearBodega(empresaA);
        productoA = crearProducto("Prod Extr A", "SKU-EXTR-A", empresaA);
        productoB = crearProducto("Prod Extr B", "SKU-EXTR-B", empresaB);
    }

    @AfterEach
    void tearDown() {
        precioSugeridoRepository.deleteAll();
        productoRepository.deleteAll();
        categoriaRepository.deleteAll();
        bodegaRepository.deleteAll();
        usuarioRepository.findAll().stream()
            .filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("buscar con producto de otra empresa → 404 y no escribe precios")
    void buscar_productoOtraEmpresa_404() throws Exception {
        mockMvc.perform(post("/api/extraccion/buscar")
                .header("Authorization", tokenEmpA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nombre\":\"silla\",\"productoId\":" + productoB.getId() + "}"))
            .andExpect(status().isNotFound());
        assertThat(precioSugeridoRepository.count()).isZero();
    }

    @Test
    @DisplayName("analizar con producto de otra empresa → 404 antes de llamar a la IA")
    void analizar_productoOtraEmpresa_404() throws Exception {
        MockMultipartFile img = new MockMultipartFile("imagen", "a.jpg", "image/jpeg", new byte[]{1, 2, 3});
        mockMvc.perform(multipart("/api/extraccion/analizar")
                .file(img)
                .param("productoId", productoB.getId().toString())
                .header("Authorization", tokenEmpA))
            .andExpect(status().isNotFound());
        assertThat(precioSugeridoRepository.count()).isZero();
    }

    @Test
    @DisplayName("producto inexistente → 404")
    void buscar_productoInexistente_404() throws Exception {
        mockMvc.perform(post("/api/extraccion/buscar")
                .header("Authorization", tokenEmpA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nombre\":\"silla\",\"productoId\":99999999}"))
            .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("vendedor sin empresa con productoId → 403")
    void buscar_sinEmpresa_403() throws Exception {
        mockMvc.perform(post("/api/extraccion/buscar")
                .header("Authorization", tokenEmpSinEmpresa)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nombre\":\"silla\",\"productoId\":" + productoA.getId() + "}"))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("comprador (sin rol de vendedor) → 403 en todas las rutas")
    void comprador_403() throws Exception {
        mockMvc.perform(post("/api/extraccion/buscar")
                .header("Authorization", userToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nombre\":\"silla\",\"productoId\":" + productoA.getId() + "}"))
            .andExpect(status().isForbidden());
        MockMultipartFile img = new MockMultipartFile("imagenes", "a.jpg", "image/jpeg", new byte[]{1, 2, 3});
        mockMvc.perform(multipart("/api/extraccion/detalles-producto").file(img)
                .header("Authorization", userToken))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/extraccion/tipo-cambio").header("Authorization", userToken))
            .andExpect(status().isForbidden());
        assertThat(precioSugeridoRepository.count()).isZero();
    }

    @Test
    @DisplayName("sin sesión → 401")
    void sinToken_401() throws Exception {
        mockMvc.perform(post("/api/extraccion/buscar")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nombre\":\"silla\"}"))
            .andExpect(status().isUnauthorized());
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

    private Bodega crearBodega(Empresa empresa) {
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega Extr");
        b.setDireccionExacta("Calle Test 1");
        b.setTelefono("00000006");
        b.setHorarioApertura(java.time.LocalTime.of(8, 0));
        b.setHorarioCierre(java.time.LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        return bodegaRepository.saveAndFlush(b);
    }

    private Producto crearProducto(String nombre, String sku, Empresa empresa) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku(sku);
        p.setPrecioVenta(10000);
        p.setPrecioCompra(5000);
        p.setStockActual(3);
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
