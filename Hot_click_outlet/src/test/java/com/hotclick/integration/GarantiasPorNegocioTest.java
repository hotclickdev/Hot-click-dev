package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Producto;
import com.hotclick.model.Rol;
import com.hotclick.model.SolicitudGarantia;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.SolicitudGarantiaRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Garantías aisladas por negocio: el vendedor solo lista y cambia las solicitudes sobre productos de su
 * propio negocio; el ADMIN de plataforma ve todas.
 */
@DisplayName("[SEGURIDAD] Garantías: cada negocio solo ve y cambia las suyas")
class GarantiasPorNegocioTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private SolicitudGarantiaRepository solicitudRepository;

    private Empresa empresaA, empresaB;
    private SolicitudGarantia solA, solB;
    private String tVendedorA, tSinNegocio;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        empresaA = empresa("Garantia A");
        empresaB = empresa("Garantia B");
        Usuario vendedorA = crearUsuario("gar-vend-a@test.cr", "Vendedor A", rolEmp);
        vendedorA.setEmpresa(empresaA);
        vendedorA = usuarioRepository.saveAndFlush(vendedorA);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(vendedorA, empresaA, "PROPIETARIO"));
        tVendedorA = "Bearer " + jwtUtil.generateToken(vendedorA.getCorreo(), vendedorA.getId(),
            Constants.ROL_EMPRENDEDOR, empresaA.getId(), empresaA.getSlug());
        Usuario sinNegocio = crearUsuario("gar-sin-neg@test.cr", "Sin negocio", rolEmp);
        tSinNegocio = tokenPara(sinNegocio, Constants.ROL_EMPRENDEDOR);

        Categoria categoria = new Categoria();
        categoria.setNombreCategoria("Cat-Garantia");
        categoria.setEstado(Constants.ESTADO_ACTIVO);
        categoria.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(categoria);

        solA = solicitud(producto("Prod A", empresaA, categoria));
        solB = solicitud(producto("Prod B", empresaB, categoria));
    }

    @AfterEach
    void tearDown() {
        solicitudRepository.deleteAll();
        productoRepository.deleteAll();
        bodegaRepository.deleteAll();
        categoriaRepository.deleteAll();
        miembroEmpresaRepository.deleteAll();
        usuarioRepository.findAll().stream().filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    private Empresa empresa(String nombre) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(nombre);
        e.setSlug("garantia-" + System.nanoTime());
        e.setCorreoEmpresa("garantia-" + System.nanoTime() + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    private Producto producto(String nombre, Empresa empresa, Categoria categoria) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku("SKU-GAR-" + System.nanoTime());
        p.setPrecioVenta(10000);
        p.setPrecioCompra(7000);
        p.setStockActual(5);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega(empresa));
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }

    private Bodega bodega(Empresa empresa) {
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega " + empresa.getNombreEmpresa());
        b.setDireccionExacta("Calle 1");
        b.setTelefono("00000007");
        b.setHorarioApertura(LocalTime.of(8, 0));
        b.setHorarioCierre(LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        return bodegaRepository.saveAndFlush(b);
    }

    private SolicitudGarantia solicitud(Producto p) {
        SolicitudGarantia s = new SolicitudGarantia();
        s.setUsuario(testUser);
        s.setProducto(p);
        s.setDescripcion("No enciende");
        return solicitudRepository.saveAndFlush(s);
    }

    private String estadoDe(SolicitudGarantia s) {
        return solicitudRepository.findById(s.getId()).orElseThrow().getEstado();
    }

    @Test
    @DisplayName("GET: el vendedor A solo ve la solicitud de su producto")
    void vendedorSoloVeLasSuyas() throws Exception {
        mockMvc.perform(get("/api/garantias/solicitudes").header("Authorization", tVendedorA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(1)))
            .andExpect(jsonPath("$.data[0].id").value(solA.getId()));
    }

    @Test
    @DisplayName("GET: el ADMIN de plataforma ve todas")
    void adminVeTodas() throws Exception {
        mockMvc.perform(get("/api/garantias/solicitudes").header("Authorization", adminToken))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(2)));
    }

    @Test
    @DisplayName("GET: vendedor sin negocio → 403, no ve nada")
    void sinNegocioNoVeNada() throws Exception {
        mockMvc.perform(get("/api/garantias/solicitudes").header("Authorization", tSinNegocio))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("PUT: el vendedor A no puede cambiar la solicitud del negocio B (403, queda igual)")
    void vendedorNoCambiaAjena() throws Exception {
        mockMvc.perform(put("/api/garantias/solicitudes/" + solB.getId() + "/estado")
                .header("Authorization", tVendedorA).contentType(MediaType.APPLICATION_JSON)
                .content("{\"estado\":\"RECHAZADA\",\"notasAdmin\":\"x\"}"))
            .andExpect(status().isForbidden());
        assertThat(estadoDe(solB)).isEqualTo("PENDIENTE");
    }

    @Test
    @DisplayName("PUT: el vendedor A sí cambia la suya")
    void vendedorCambiaLaSuya() throws Exception {
        // En master la respuesta puede dar 500 al serializar relaciones LAZY (lo arregla #774); aquí solo
        // importa que la guarda de negocio deje pasar y que el cambio se guarde.
        mockMvc.perform(put("/api/garantias/solicitudes/" + solA.getId() + "/estado")
                .header("Authorization", tVendedorA).contentType(MediaType.APPLICATION_JSON)
                .content("{\"estado\":\"EN_REVISION\"}"))
            .andExpect(r -> assertThat(r.getResponse().getStatus()).isNotEqualTo(403));
        assertThat(estadoDe(solA)).isEqualTo("EN_REVISION");
    }
}
