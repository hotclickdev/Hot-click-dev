package com.hotclick.integration;

import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Los listados públicos aguantan page/size fuera de rango sin 500: lo muy fuera
 * de rango lo rechaza el filtro global con 400, y lo que pasa (page 0-10000,
 * size 1-10000) lo acota cada endpoint a su propio tope. La búsqueda del
 * marketplace usa funciones de Postgres (tsvector), así que su camino 200
 * (offset en long, size acotado a 100) corre en MarketplaceVisibilidadPostgresTest.
 */
@DisplayName("Listados públicos: page/size fuera de rango nunca 500 (400 o acotado)")
class PaginasPublicasAcotadasTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository  empresaRepository;
    @Autowired private ProductoRepository  productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository    bodegaRepository;

    private Categoria categoria;
    private Empresa   tienda;
    private String    slug;

    @BeforeEach
    void setUp() {
        categoria = obtenerOCrearCategoria();
        tienda = crearEmpresa("Tienda Paginas", "tienda-paginas", "paginas@test.cr", "ACTIVO", true);
        crearProducto("Prod Paginas", "SKU-PAG-1", tienda, true);
        slug = tienda.getSlug();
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
    @DisplayName("Tienda: size=0, size=-1, page=-1 y page=2147483647 dan 400 (filtro global), nunca 500")
    void tienda_pageSizeFueraDeRango_responde400() throws Exception {
        mockMvc.perform(get("/api/tienda/" + slug + "/productos").param("size", "0"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/tienda/" + slug + "/productos").param("size", "-1"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/tienda/" + slug + "/productos").param("page", "-1"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/tienda/" + slug + "/productos").param("page", "2147483647"))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Marketplace: size=0, size=-1, page=-1 y page=2147483647 dan 400 (filtro global), nunca 500")
    void marketplace_pageSizeFueraDeRango_responde400() throws Exception {
        mockMvc.perform(get("/api/marketplace/buscar").param("size", "0"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/marketplace/buscar").param("size", "-1"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/marketplace/buscar").param("page", "-1").param("size", "0"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/marketplace/buscar").param("page", "2147483647"))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Página normal sigue devolviendo el producto; size sobre el tope del endpoint se recorta")
    void paginaNormal_devuelveLoMismoQueAntes() throws Exception {
        mockMvc.perform(get("/api/tienda/" + slug + "/productos"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content.length()").value(1))
            .andExpect(jsonPath("$.data.content[0].nombreProducto").value("Prod Paginas"));

        // size=10000 pasa el filtro y llega al endpoint, que lo recorta a su tope (50)
        mockMvc.perform(get("/api/tienda/" + slug + "/productos").param("size", "10000"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content.length()").value(1));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private Empresa crearEmpresa(String nombre, String slug, String correo,
                                 String estadoEmpresa, boolean visible) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(nombre);
        e.setSlug(slug);
        e.setCorreoEmpresa(correo);
        e.setEstadoEmpresa(estadoEmpresa);
        e.setVisibilidadPublica(visible);
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    private Producto crearProducto(String nombre, String sku, Empresa empresa, boolean visibleCatalogo) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku(sku);
        p.setPrecioVenta(10000);
        p.setPrecioCompra(6000);
        p.setStockActual(5);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(visibleCatalogo);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(crearBodega("Bodega " + sku, empresa));
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }

    private Bodega crearBodega(String nombre, Empresa empresa) {
        Bodega b = new Bodega();
        b.setNombreBodega(nombre);
        b.setDireccionExacta("Calle Test 1");
        b.setTelefono("00000006");
        b.setHorarioApertura(java.time.LocalTime.of(8, 0));
        b.setHorarioCierre(java.time.LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        return bodegaRepository.saveAndFlush(b);
    }

    private Categoria obtenerOCrearCategoria() {
        return categoriaRepository.findAll().stream().findFirst().orElseGet(() -> {
            Categoria c = new Categoria();
            c.setNombreCategoria("Test-Cat-Paginas");
            c.setEstado(Constants.ESTADO_ACTIVO);
            c.setAdminCliente(adminUser);
            return categoriaRepository.saveAndFlush(c);
        });
    }
}
