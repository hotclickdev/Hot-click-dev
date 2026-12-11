package com.hotclick.integration;

import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Límites de planes del 4-dic-2026 (V298): Emprendedor 5 productos / 1 persona (con reportes, decisión del dueño 5-dic-2026);
 * PyME 15 productos / 2 personas / 1 bodega (sin sucursales). Los límites solo frenan crear:
 * lo que un negocio ya tiene por encima se conserva y se puede editar.
 */
@DisplayName("Planes dic-2026: Emprendedor 5 productos y PyME 15; editar no choca con el límite")
class PlanesLimitesDic2026Test extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private PlanRepository planRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private SucursalRepository sucursalRepository;

    private Categoria categoria;

    @BeforeEach
    void setUp() {
        Categoria c = new Categoria();
        c.setNombreCategoria("Test-Cat-Planes");
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(c);
    }

    @AfterEach
    void tearDown() {
        productoRepository.deleteAll();
        sucursalRepository.deleteAll();
        bodegaRepository.deleteAll();
        categoriaRepository.deleteById(categoria.getId());
        miembroEmpresaRepository.deleteAll();
        usuarioRepository.findAll().forEach(u -> { u.setEmpresa(null); u.setEmpresaRegistro(null); usuarioRepository.save(u); });
        empresaRepository.findAll().stream().filter(e -> e.getSlug().startsWith("pld-")).forEach(empresaRepository::delete);
    }

    @Test
    @DisplayName("la siembra deja los límites nuevos y Negocio Plus sin tope")
    void planesSembradosConLimitesNuevos() {
        Plan emp = planRepository.findByNombre("EMPRENDEDOR").orElseThrow();
        assertThat(emp.getMaxProductos()).isEqualTo(5);
        assertThat(emp.getMaxUsuarios()).isEqualTo(1);
        assertThat(emp.getMaxBodegas()).isEqualTo(1);
        assertThat(emp.getMaxCajas()).isEqualTo(1);
        assertThat(emp.getTieneReportes()).isTrue();
        assertThat(emp.getTieneCompras()).isFalse();
        assertThat(emp.getTieneCrm()).isFalse();
        assertThat(emp.getMaxCreditosAi()).isZero();

        Plan pyme = planRepository.findByNombre("PYME").orElseThrow();
        assertThat(pyme.getMaxProductos()).isEqualTo(15);
        assertThat(pyme.getMaxUsuarios()).isEqualTo(2);
        assertThat(pyme.getMaxBodegas()).isEqualTo(1);
        assertThat(pyme.getMaxCajas()).isEqualTo(2);
        assertThat(pyme.getTieneReportes()).isTrue();
        assertThat(pyme.getTieneCompras()).isTrue();
        assertThat(pyme.getTieneCrm()).isFalse();
        assertThat(pyme.getMaxCreditosAi()).isEqualTo(10);

        Plan plus = planRepository.findByNombre("NEGOCIO_PLUS").orElseThrow();
        assertThat(plus.getMaxProductos()).isEqualTo(-1);
        assertThat(plus.getMaxUsuarios()).isEqualTo(-1);
        assertThat(plus.getMaxBodegas()).isEqualTo(-1);
        assertThat(plus.getMaxCreditosAi()).isEqualTo(-1);
    }

    @Test
    @DisplayName("V298 solo actualiza límites de EMPRENDEDOR y PYME: no toca precio, comisión ni Negocio Plus")
    void migracionV298() throws IOException {
        String sql;
        try (InputStream in = getClass().getResourceAsStream("/db/migration/V298__ajuste_planes_dic_2026.sql")) {
            assertThat(in).isNotNull();
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertThat(sql).contains("WHERE nombre = 'EMPRENDEDOR'", "WHERE nombre = 'PYME'",
            "max_productos   = 5", "max_productos   = 15", "max_creditos_ai = 10");
        assertThat(sql).doesNotContain("NEGOCIO_PLUS'", "precio_mensual", "comision_porcentaje")
            .doesNotContainIgnoringCase("DELETE").doesNotContainIgnoringCase("DROP");
    }

    @Test
    @DisplayName("Emprendedor con 7 productos (sobre el tope de 5): no crea el siguiente, pero edita los que ya tiene")
    void emprendedorNoCreaPeroEditaSobreElTope() throws Exception {
        Empresa e = empresa("pld-emp", "EMPRENDEDOR");
        String token = token(dueno("pld-emp@test.cr", e), e);
        Bodega b = bodega(e);
        Producto existente = null;
        for (int i = 1; i <= 7; i++) existente = producto("Prod emp " + i, e, b);

        assertThat(st(post("/api/productos").contentType(MediaType.APPLICATION_JSON)
            .content(body("Sexto o más", b)), token)).isEqualTo(403);
        assertThat(productoRepository.countProductosActivosByEmpresaId(e.getId())).isEqualTo(7);

        assertThat(st(put("/api/productos/" + existente.getId()).contentType(MediaType.APPLICATION_JSON)
            .content(body("Prod emp editado", b)), token)).isEqualTo(200);
        assertThat(productoRepository.findById(existente.getId()).orElseThrow().getNombreProducto())
            .isEqualTo("Prod emp editado");
    }

    @Test
    @DisplayName("Emprendedor con 4 productos sí crea el quinto")
    void emprendedorCreaHastaCinco() throws Exception {
        Empresa e = empresa("pld-emp5", "EMPRENDEDOR");
        String token = token(dueno("pld-emp5@test.cr", e), e);
        Bodega b = bodega(e);
        for (int i = 1; i <= 4; i++) producto("Prod emp5 " + i, e, b);

        assertThat(st(post("/api/productos").contentType(MediaType.APPLICATION_JSON)
            .content(body("Quinto", b)), token)).isEqualTo(200);
        assertThat(st(post("/api/productos").contentType(MediaType.APPLICATION_JSON)
            .content(body("Sexto", b)), token)).isEqualTo(403);
    }

    @Test
    @DisplayName("PyME con 15 productos no crea el 16")
    void pymeNoCreaElDieciseis() throws Exception {
        Empresa e = empresa("pld-pyme", "PYME");
        String token = token(dueno("pld-pyme@test.cr", e), e);
        Bodega b = bodega(e);
        for (int i = 1; i <= 15; i++) producto("Prod pyme " + i, e, b);

        assertThat(st(post("/api/productos").contentType(MediaType.APPLICATION_JSON)
            .content(body("Dieciseis", b)), token)).isEqualTo(403);
        assertThat(productoRepository.countProductosActivosByEmpresaId(e.getId())).isEqualTo(15);
    }

    @Test
    @DisplayName("Emprendedor no puede invitar a una segunda persona")
    void emprendedorNoInvitaSegundaPersona() throws Exception {
        Empresa e = empresa("pld-inv", "EMPRENDEDOR");
        String token = token(dueno("pld-inv@test.cr", e), e);

        assertThat(st(post("/api/empresa/equipo").contentType(MediaType.APPLICATION_JSON).content(
            "{\"nombre\":\"Segunda\",\"correo\":\"pld-inv-2@test.cr\",\"password\":\"Temporal123!\",\"rolEnEmpresa\":\"EDITOR\"}"),
            token)).isEqualTo(403);
        assertThat(usuarioRepository.findByCorreo("pld-inv-2@test.cr")).isEmpty();
    }

    @Test
    @DisplayName("PyME no puede crear una sucursal (varias ubicaciones solo en Negocio Plus)")
    void pymeNoCreaSucursal() throws Exception {
        Empresa e = empresa("pld-suc", "PYME");
        String token = token(dueno("pld-suc@test.cr", e), e);

        assertThat(st(post("/api/sucursales").contentType(MediaType.APPLICATION_JSON)
            .content("{\"nombre\":\"Local 2\",\"ubicacion\":\"San José\"}"), token)).isEqualTo(403);

        // Control: el 403 viene del plan, no del rol ni de la ruta.
        Empresa plus = empresa("pld-suc-plus", "NEGOCIO_PLUS");
        String tPlus = token(dueno("pld-suc-plus@test.cr", plus), plus);
        assertThat(st(post("/api/sucursales").contentType(MediaType.APPLICATION_JSON)
            .content("{\"nombre\":\"Local 2\",\"ubicacion\":\"San José\"}"), tPlus)).isNotEqualTo(403);
    }

    @Test
    @DisplayName("Emprendedor y PyME acceden a reportes financieros y al panel ejecutivo (el gate de reportes los permite)")
    void reportesEmprendedorYPyme() throws Exception {
        Empresa emp = empresa("pld-rep-emp", "EMPRENDEDOR");
        String tEmp = token(dueno("pld-rep-emp@test.cr", emp), emp);
        assertThat(st(get("/api/admin/finanzas/reporte-iva"), tEmp)).isNotEqualTo(403);
        assertThat(st(get("/api/admin/executive/dashboard"), tEmp)).isNotEqualTo(403);

        Empresa pyme = empresa("pld-rep-pyme", "PYME");
        String tPyme = token(dueno("pld-rep-pyme@test.cr", pyme), pyme);
        assertThat(st(get("/api/admin/finanzas/reporte-iva"), tPyme)).isNotEqualTo(403);
        assertThat(st(get("/api/admin/executive/dashboard"), tPyme)).isNotEqualTo(403);
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private Empresa empresa(String slug, String plan) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(slug); e.setNombreComercial(slug); e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr"); e.setEstadoEmpresa("ACTIVO"); e.setFechaRegistro(LocalDateTime.now());
        e.setPlan(planRepository.findByNombre(plan).orElseThrow());
        e.setPlanSaas(plan);
        return empresaRepository.saveAndFlush(e);
    }

    private Usuario dueno(String correo, Empresa e) {
        Usuario u = crearUsuario(correo, "Dueño", obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5));
        u.setEmpresa(e);
        u = usuarioRepository.saveAndFlush(u);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(u, e, "PROPIETARIO"));
        return u;
    }

    private String token(Usuario u, Empresa e) {
        return "Bearer " + jwtUtil.generateToken(u.getCorreo(), u.getId(), Constants.ROL_EMPRENDEDOR, e.getId(), e.getSlug());
    }

    private Bodega bodega(Empresa e) {
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega " + e.getSlug());
        b.setDireccionExacta("Calle Test 1");
        b.setTelefono("00000006");
        b.setHorarioApertura(java.time.LocalTime.of(8, 0));
        b.setHorarioCierre(java.time.LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(e);
        b.setEstado(Constants.ESTADO_ACTIVO);
        return bodegaRepository.saveAndFlush(b);
    }

    private Producto producto(String nombre, Empresa e, Bodega b) {
        Producto p = new Producto();
        p.setNombreProducto(nombre);
        p.setSku("PLD-" + System.nanoTime());
        p.setPrecioVenta(10000);
        p.setPrecioCompra(5000);
        p.setStockActual(3);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setCategoria(categoria);
        p.setEmpresa(e);
        p.setBodega(b);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }

    private String body(String nombre, Bodega b) {
        return String.format(
            "{\"nombreProducto\":\"%s\",\"sku\":\"PLD-B-%d\",\"precioVenta\":12000,\"precioCompra\":6000," +
            "\"stockActual\":2,\"stockMinimo\":1,\"categoriaId\":%d,\"bodegaId\":%d}",
            nombre, System.nanoTime(), categoria.getId(), b.getId());
    }

    private int st(MockHttpServletRequestBuilder b, String token) throws Exception {
        return mockMvc.perform(b.header("Authorization", token)).andReturn().getResponse().getStatus();
    }
}
