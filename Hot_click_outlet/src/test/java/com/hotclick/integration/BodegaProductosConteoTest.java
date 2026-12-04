package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * QA P0-3: "Mis Bodegas" mostraba "0 productos" aunque el producto sí quedaba en una bodega
 * (la API no devolvía el conteo y la pantalla lo fijaba en 0). Además la bodega que llega en el
 * cuerpo del alta se valida contra la empresa del token (nunca se confía en el body).
 */
@DisplayName("[QA P0-3] Bodegas: conteo de productos y asignación de bodega al crear")
class BodegaProductosConteoTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;

    private Empresa empresaA;
    private Empresa empresaB;
    private String tokenA;
    private Bodega bodegaA1;
    private Bodega bodegaA2;
    private Bodega bodegaB;
    private Categoria categoria;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        empresaA = crearEmpresa("Conteo Alpha", "conteo-alpha");
        empresaB = crearEmpresa("Conteo Beta", "conteo-beta");
        Usuario duenoA = crearUsuario("conteo-a@test.cr", "Dueno Conteo A", rolEmp);
        duenoA.setEmpresa(empresaA);
        duenoA = usuarioRepository.saveAndFlush(duenoA);
        tokenA = "Bearer " + jwtUtil.generateToken(duenoA.getCorreo(), duenoA.getId(),
            Constants.ROL_EMPRENDEDOR, empresaA.getId(), empresaA.getSlug());
        categoria = categoriaRepository.findAll().stream().findFirst().orElseGet(() -> {
            Categoria c = new Categoria();
            c.setNombreCategoria("Cat-Conteo");
            c.setEstado(Constants.ESTADO_ACTIVO);
            c.setAdminCliente(adminUser);
            return categoriaRepository.saveAndFlush(c);
        });
        bodegaA1 = crearBodega("Bodega A1", empresaA, 0);
        bodegaA2 = crearBodega("Bodega A2", empresaA, 5);
        bodegaB = crearBodega("Bodega B", empresaB, 0);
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

    @Test
    @DisplayName("El listado trae productosActivos por bodega y no cuenta los de otro negocio")
    void listado_traeConteoPorBodega() throws Exception {
        crearProducto("P1", "SKU-CNT-1", empresaA, bodegaA1);
        crearProducto("P2", "SKU-CNT-2", empresaA, bodegaA1);
        crearProducto("Ajeno", "SKU-CNT-3", empresaB, bodegaB);

        mockMvc.perform(get("/api/bodegas").header("Authorization", tokenA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[?(@.id==" + bodegaA1.getId() + ")].productosActivos").value(2))
            .andExpect(jsonPath("$.data[?(@.id==" + bodegaA2.getId() + ")].productosActivos").value(0));
    }

    @Test
    @DisplayName("Los productos dados de baja no cuentan en la bodega")
    void listado_noCuentaProductosInactivos() throws Exception {
        Producto p = crearProducto("Baja", "SKU-CNT-4", empresaA, bodegaA1);
        p.setEstado(Constants.ESTADO_INACTIVO);
        productoRepository.saveAndFlush(p);

        mockMvc.perform(get("/api/bodegas").header("Authorization", tokenA))
            .andExpect(jsonPath("$.data[?(@.id==" + bodegaA1.getId() + ")].productosActivos").value(0));
    }

    @Test
    @DisplayName("Alta sin bodegaId: queda en la primera bodega del negocio y el conteo la refleja")
    void alta_sinBodega_vaALaPrincipalYSeCuenta() throws Exception {
        mockMvc.perform(post("/api/productos").header("Authorization", tokenA)
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo("Sin bodega", "SKU-CNT-5", null)))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/bodegas").header("Authorization", tokenA))
            .andExpect(jsonPath("$.data[?(@.id==" + bodegaA1.getId() + ")].productosActivos").value(1));
    }

    @Test
    @DisplayName("Alta con bodegaId de su negocio: queda en la bodega elegida")
    void alta_conBodegaPropia_quedaEnLaElegida() throws Exception {
        mockMvc.perform(post("/api/productos").header("Authorization", tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo("Segunda", "SKU-CNT-6", bodegaA2.getId())))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/bodegas").header("Authorization", tokenA))
            .andExpect(jsonPath("$.data[?(@.id==" + bodegaA1.getId() + ")].productosActivos").value(0))
            .andExpect(jsonPath("$.data[?(@.id==" + bodegaA2.getId() + ")].productosActivos").value(1));
    }

    @Test
    @DisplayName("[IDOR] Alta con bodegaId de otro negocio: rechazada y no se crea el producto")
    void alta_conBodegaAjena_rechazada() throws Exception {
        long antes = productoRepository.count();
        mockMvc.perform(post("/api/productos").header("Authorization", tokenA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo("Intruso", "SKU-CNT-7", bodegaB.getId())))
            .andExpect(status().is4xxClientError());
        assertThat(productoRepository.count()).isEqualTo(antes);
    }

    @Test
    @DisplayName("Alta con negocio sin aprobar: queda pausado y el mensaje dice que se publica al aprobar")
    void alta_negocioPendiente_mensajeExplicaPausa() throws Exception {
        empresaA.setVisibilidadPublica(false);
        empresaRepository.saveAndFlush(empresaA);
        mockMvc.perform(post("/api/productos").header("Authorization", tokenA)
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo("Pendiente", "SKU-CNT-8", null)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.visibleCatalogo").value(false))
            .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("aprobado")));
    }

    private String cuerpo(String nombre, String sku, Long bodegaId) {
        return String.format(
            "{\"nombreProducto\":\"%s\",\"sku\":\"%s\",\"precioVenta\":12000,\"precioCompra\":8000,"
                + "\"stockActual\":20,\"stockMinimo\":1,\"categoriaId\":%d%s}",
            nombre, sku, categoria.getId(), bodegaId == null ? "" : ",\"bodegaId\":" + bodegaId);
    }

    private Empresa crearEmpresa(String nombre, String slug) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(nombre);
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    private Bodega crearBodega(String nombre, Empresa empresa, int segundosDespues) {
        Bodega b = new Bodega();
        b.setNombreBodega(nombre);
        b.setDireccionExacta("Calle Conteo 1");
        b.setTelefono("00000003");
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        b.setFechaCreacion(LocalDateTime.now().plusSeconds(segundosDespues));
        return bodegaRepository.saveAndFlush(b);
    }

    private Producto crearProducto(String nombre, String sku, Empresa empresa, Bodega bodega) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku(sku);
        p.setPrecioVenta(10000);
        p.setPrecioCompra(7000);
        p.setStockActual(5);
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
