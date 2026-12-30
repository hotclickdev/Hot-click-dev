package com.hotclick.integration;

import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * NIVEL: CRÍTICO — invariante legal del marketplace
 *
 * Los productos de TODAS las empresas aprobadas deben aparecer en el catálogo
 * público (/api/productos). Ocultar productos de un emprendedor pagante es un
 * incumplimiento contractual (incidente 2026-07-12: aprobar una empresa no
 * restauraba visibilidad_publica y su catálogo entero desaparecía de la web).
 *
 * Si un cambio tuyo hace fallar estos tests, NO los "arregles" tocando el
 * test: estás repitiendo el incidente. Ver skill visibilidad-catalogo-marketplace.
 */
@DisplayName("[CRÍTICO] Visibilidad del catálogo marketplace (CatalogoMarketplace)")
class CatalogoMarketplaceTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository   empresaRepository;
    @Autowired private ProductoRepository  productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository    bodegaRepository;
    @Autowired private SolicitudAprobacionRepository solicitudAprobacionRepository;
    @Autowired private org.springframework.cache.CacheManager cacheManager;

    private Categoria categoria;

    @BeforeEach
    void setUp() {
        // CacheConfig registra Caffeine como bean propio (spring.cache.type=none no
        // lo apaga): sin este clear, una página cacheada del catálogo de un test
        // anterior contamina los asserts de contenido.
        var cache = cacheManager.getCache("productos-publicos");
        if (cache != null) cache.clear();
        categoria = obtenerOCrearCategoria();
    }

    @AfterEach
    void tearDown() {
        solicitudAprobacionRepository.deleteAll();
        productoRepository.deleteAll();
        categoriaRepository.deleteAll();
        bodegaRepository.deleteAll();
        usuarioRepository.findAll().stream()
            .filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    // ── T-MKT-001: el invariante — productos de TODAS las empresas aprobadas ──
    @Test
    @DisplayName("T-MKT-001 | CRÍTICO — Catálogo público contiene productos de TODAS las empresas aprobadas")
    void catalogoPublico_incluyeTodasLasEmpresasAprobadas() throws Exception {
        Empresa a = crearEmpresa("Marketplace A", "mkt-a", "mkt-a@test.cr", "ACTIVO", true);
        Empresa b = crearEmpresa("Marketplace B", "mkt-b", "mkt-b@test.cr", "ACTIVO", true);
        crearProducto("Prod Empresa A", "SKU-MKT-A1", a, true);
        crearProducto("Prod Empresa B", "SKU-MKT-B1", b, true);

        mockMvc.perform(get("/api/productos?size=50"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[?(@.nombreProducto == 'Prod Empresa A')]").exists())
            .andExpect(jsonPath("$.data.content[?(@.nombreProducto == 'Prod Empresa B')]").exists());
    }

    @Test
    @DisplayName("T-MKT-008 | REQUIERE_MEMBRESIA no se lista aunque la tienda esté ACTIVO y visible")
    void catalogoPublico_ocultaMembresiaSinConfirmar() throws Exception {
        Empresa sinPago = crearEmpresa("Sin Membresia", "mkt-sin-pago", "mkt-sin-pago@test.cr", "ACTIVO", true);
        sinPago.setEstadoPlan(Constants.ESTADO_PLAN_REQUIERE_MEMBRESIA);
        empresaRepository.saveAndFlush(sinPago);
        crearProducto("Prod Sin Membresia", "SKU-MKT-SM1", sinPago, true);
        Empresa alDia = crearEmpresa("Al Dia", "mkt-al-dia", "mkt-al-dia@test.cr", "ACTIVO", true);
        crearProducto("Prod Al Dia", "SKU-MKT-AD1", alDia, true);

        mockMvc.perform(get("/api/productos?size=50"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[?(@.nombreProducto == 'Prod Sin Membresia')]").doesNotExist())
            .andExpect(jsonPath("$.data.content[?(@.nombreProducto == 'Prod Al Dia')]").exists());

        mockMvc.perform(get("/api/tienda/" + alDia.getSlug()))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/tienda/" + sinPago.getSlug()))
            .andExpect(status().isNotFound());
    }

    // ── T-MKT-002: el negativo legítimo — empresa pendiente no aparece ────────
    @Test
    @DisplayName("T-MKT-002 | CRÍTICO — Productos de empresa PENDIENTE_APROBACION no aparecen en el catálogo")
    void catalogoPublico_excluyeEmpresaPendiente() throws Exception {
        Empresa pendiente = crearEmpresa("Pendiente X", "mkt-pend", "mkt-pend@test.cr",
            "PENDIENTE_APROBACION", false);
        crearProducto("Prod Pendiente", "SKU-MKT-P1", pendiente, false);

        mockMvc.perform(get("/api/productos?size=50"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[?(@.nombreProducto == 'Prod Pendiente')]").doesNotExist());
    }

    // ── T-MKT-003: la regresión directa del incidente 2026-07-12 ──────────────
    @Test
    @DisplayName("T-MKT-003 | CRÍTICO — Aprobar empresa restaura visibilidad Y publica sus productos")
    void aprobarEmpresa_publicaSuCatalogo() throws Exception {
        Empresa pendiente = crearEmpresa("Nueva Tienda", "mkt-nueva", "mkt-nueva@test.cr",
            "PENDIENTE_APROBACION", false);
        Producto oculto = crearProducto("Prod Recien Aprobado", "SKU-MKT-N1", pendiente, false);

        mockMvc.perform(put("/api/admin/solicitudes-aprobacion/" + pendiente.getId() + "/aprobar")
                .header("Authorization", adminToken))
            .andExpect(status().isOk());

        Empresa releida = empresaRepository.findById(pendiente.getId()).orElseThrow();
        assertEquals("ACTIVO", releida.getEstadoEmpresa());
        assertTrue(Boolean.TRUE.equals(releida.getVisibilidadPublica()),
            "Aprobar la empresa debe restaurar visibilidad_publica=true (bug 2026-07-12)");
        assertTrue(Boolean.TRUE.equals(
                productoRepository.findById(oculto.getId()).orElseThrow().getVisibleCatalogo()),
            "Aprobar la empresa debe publicar sus productos activos");

        mockMvc.perform(get("/api/productos?size=50"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[?(@.nombreProducto == 'Prod Recien Aprobado')]").exists());
    }

    // ── T-MKT-004: la ruta alterna de activación hace lo mismo ────────────────
    @Test
    @DisplayName("T-MKT-004 | CRÍTICO — PUT /api/admin/empresas/{id}/estado ACTIVO también publica el catálogo")
    void cambiarEstadoActivo_publicaSuCatalogo() throws Exception {
        Empresa pendiente = crearEmpresa("Tienda Estado", "mkt-estado", "mkt-estado@test.cr",
            "PENDIENTE_APROBACION", false);
        Producto oculto = crearProducto("Prod Via Estado", "SKU-MKT-E1", pendiente, false);

        mockMvc.perform(put("/api/admin/empresas/" + pendiente.getId() + "/estado")
                .header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"estadoEmpresa\":\"ACTIVO\"}"))
            .andExpect(status().isOk());

        Empresa releida = empresaRepository.findById(pendiente.getId()).orElseThrow();
        assertTrue(Boolean.TRUE.equals(releida.getVisibilidadPublica()));
        assertTrue(Boolean.TRUE.equals(
            productoRepository.findById(oculto.getId()).orElseThrow().getVisibleCatalogo()));
    }

    // ── T-MKT-005: producto nuevo de empresa ya aprobada nace publicado ───────
    @Test
    @DisplayName("T-MKT-005 | CRÍTICO — Producto nuevo de empresa aprobada nace visible, sin aprobación por producto")
    void productoNuevoDeEmpresaAprobada_naceVisible() throws Exception {
        Empresa aprobada = crearEmpresa("Aprobada Alta", "mkt-alta", "mkt-alta@test.cr", "ACTIVO", true);
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        Usuario emprendedor = crearUsuario("mkt-emp@test.cr", "Emp Mkt", rolEmp);
        emprendedor.setEmpresa(aprobada);
        usuarioRepository.saveAndFlush(emprendedor);
        String tokenEmp = tokenPara(emprendedor, Constants.ROL_EMPRENDEDOR);
        Bodega bodega = crearBodega("Bodega Mkt", aprobada);

        String body = String.format(
            "{\"nombreProducto\":\"Prod Alta Directa\",\"sku\":\"SKU-MKT-D1\"," +
            "\"precioVenta\":12000,\"precioCompra\":8000,\"stockActual\":3," +
            "\"stockMinimo\":1,\"categoriaId\":%d,\"bodegaId\":%d}",
            categoria.getId(), bodega.getId());

        mockMvc.perform(post("/api/productos")
                .header("Authorization", tokenEmp)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.message").value("Producto creado"))
            .andExpect(jsonPath("$.data.visibleCatalogo").value(true));

        assertEquals(0,
            solicitudAprobacionRepository.countByEstadoSolicitudAndTipoEntidad("PENDIENTE", "PRODUCTO"),
            "Alta de producto no debe crear cola PRODUCTO — el gate es el negocio");

        mockMvc.perform(get("/api/productos?size=50"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[?(@.nombreProducto == 'Prod Alta Directa')]").exists());
    }

    // ── T-MKT-006: sin tienda propia de plataforma (V120) ─────────────────────
    @Test
    @DisplayName("T-MKT-006 | CRÍTICO — Producto sin empresa o de empresa INACTIVA no aparece en el catálogo")
    void catalogoPublico_excluyeHuerfanosYEmpresaInactiva() throws Exception {
        Empresa inactiva = crearEmpresa("Plataforma Seed", "mkt-seed", "mkt-seed@test.cr", "INACTIVO", false);
        crearProducto("Prod Seed Inactivo", "SKU-MKT-SEED", inactiva, true);

        Producto huerfano = crearProducto("Prod Huerfano", "SKU-MKT-NULL", inactiva, true);
        huerfano.setEmpresa(null);
        productoRepository.saveAndFlush(huerfano);

        mockMvc.perform(get("/api/productos?size=50"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[?(@.nombreProducto == 'Prod Seed Inactivo')]").doesNotExist())
            .andExpect(jsonPath("$.data.content[?(@.nombreProducto == 'Prod Huerfano')]").doesNotExist());
    }

    // ── T-MKT-007: el conteo por categoría usa el mismo gate que el catálogo ──
    @Test
    @DisplayName("T-MKT-007 | Categorías con productos cuentan solo lo que el catálogo público muestra")
    void categoriasConProductos_cuentaConElGateDelCatalogo() throws Exception {
        Empresa a = crearEmpresa("Conteo A", "mkt-conteo-a", "mkt-conteo-a@test.cr", "ACTIVO", true);
        Empresa b = crearEmpresa("Conteo B", "mkt-conteo-b", "mkt-conteo-b@test.cr", "ACTIVO", true);
        Empresa pendiente = crearEmpresa("Conteo P", "mkt-conteo-p", "mkt-conteo-p@test.cr",
            "PENDIENTE_APROBACION", false);
        crearProducto("Conteo A1", "SKU-MKT-CA1", a, true);
        crearProducto("Conteo B1", "SKU-MKT-CB1", b, true);
        crearProducto("Conteo P1", "SKU-MKT-CP1", pendiente, false);

        mockMvc.perform(get("/api/categorias/publicas/con-productos"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[?(@.id == " + categoria.getId() + ")].cantidad").value(2));
    }

    @Test
    @DisplayName("Página de categoría: totales y negocios solo con el gate público; el catálogo trae solo esa categoría")
    void paginaDeCategoria_soloNegociosYProductosPublicos() throws Exception {
        Empresa grande = crearEmpresa("Pag Grande", "mkt-pag-g", "mkt-pag-g@test.cr", "ACTIVO", true);
        Empresa chica = crearEmpresa("Pag Chica", "mkt-pag-c", "mkt-pag-c@test.cr", "ACTIVO", true);
        Empresa sinPago = crearEmpresa("Pag Sin Pago", "mkt-pag-s", "mkt-pag-s@test.cr", "ACTIVO", true);
        sinPago.setEstadoPlan(Constants.ESTADO_PLAN_REQUIERE_MEMBRESIA);
        empresaRepository.saveAndFlush(sinPago);
        Empresa pendiente = crearEmpresa("Pag Pendiente", "mkt-pag-p", "mkt-pag-p@test.cr", "PENDIENTE_APROBACION", false);
        crearProducto("Pag C1", "SKU-PAG-C1", chica, true);
        crearProducto("Pag G1", "SKU-PAG-G1", grande, true);
        crearProducto("Pag G2", "SKU-PAG-G2", grande, true);
        crearProducto("Pag G3 oculto", "SKU-PAG-G3", grande, false);
        crearProducto("Pag S1", "SKU-PAG-S1", sinPago, true);
        crearProducto("Pag P1", "SKU-PAG-P1", pendiente, true);
        Categoria otra = new Categoria();
        otra.setNombreCategoria("Otra Mkt");
        otra.setEstado(Constants.ESTADO_ACTIVO);
        otra.setAdminCliente(adminUser);
        otra = categoriaRepository.saveAndFlush(otra);
        Producto ajeno = crearProducto("Pag de otra", "SKU-PAG-O1", grande, true);
        ajeno.setCategoria(otra);
        productoRepository.saveAndFlush(ajeno);

        String slug = com.hotclick.seo.SeoSlugs.desde(categoria.getNombreCategoria());
        mockMvc.perform(get("/api/categorias/publicas/" + slug))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.productos").value(3))
            .andExpect(jsonPath("$.data.totalNegocios").value(2))
            .andExpect(jsonPath("$.data.negocios.length()").value(2))
            .andExpect(jsonPath("$.data.negocios[0].slug").value("mkt-pag-g"))
            .andExpect(jsonPath("$.data.negocios[0].productos").value(2))
            .andExpect(jsonPath("$.data.negocios[0].calificacion").value(org.hamcrest.Matchers.nullValue()))
            .andExpect(jsonPath("$.data.negocios[1].slug").value("mkt-pag-c"));

        mockMvc.perform(get("/api/productos?size=50&categoria=" + slug))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content.length()").value(3))
            .andExpect(jsonPath("$.data.content[?(@.nombreProducto == 'Pag de otra')]").doesNotExist())
            .andExpect(jsonPath("$.data.content[?(@.nombreProducto == 'Pag G3 oculto')]").doesNotExist());
    }

    @Test
    @DisplayName("Categoría inexistente: 404 en la página y en el catálogo")
    void categoriaInexistente_404() throws Exception {
        mockMvc.perform(get("/api/categorias/publicas/no-existe")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/productos?categoria=no-existe")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("ADMIN pausa un producto de empresa ACTIVA y deja de verse; Publicar lo restaura")
    void adminPausaYPublicaProducto_catalogoSigueLaDecision() throws Exception {
        Empresa activa = crearEmpresa("Tienda Pausa Admin", "mkt-pausa-adm", "mkt-pausa-adm@test.cr",
            "ACTIVO", true);
        Producto pausable = crearProducto("Prod Pausable Admin", "SKU-MKT-PA1", activa, true);

        mockMvc.perform(patch("/api/productos/" + pausable.getId() + "/visibilidad-catalogo")
                .header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"visibleCatalogo\":false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.visibleCatalogo").value(false));

        mockMvc.perform(get("/api/productos?size=50"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[?(@.nombreProducto == 'Prod Pausable Admin')]").doesNotExist());

        mockMvc.perform(patch("/api/productos/" + pausable.getId() + "/visibilidad-catalogo")
                .header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"visibleCatalogo\":true}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.visibleCatalogo").value(true));

        mockMvc.perform(get("/api/productos?size=50"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.content[?(@.nombreProducto == 'Prod Pausable Admin')]").exists());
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
            c.setNombreCategoria("Test-Cat-Mkt");
            c.setEstado(Constants.ESTADO_ACTIVO);
            c.setAdminCliente(adminUser);
            return categoriaRepository.saveAndFlush(c);
        });
    }
}
