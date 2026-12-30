package com.hotclick.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@DisplayName("[SEGURIDAD] Qué ve el equipo de inventario (bodega, existencias, costos)")
class InventarioVisibilidadEmpleadoTest extends BaseIntegrationTest {

    private static final String CONFIG = "/api/empresa/inventario-visibilidad";
    private static final String OCULTAR_TODO = "{\"bodega\":false,\"existencias\":false,\"costos\":false}";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private MiembroEmpresaRepository miembroEmpresaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private ProveedorRepository proveedorRepository;
    @Autowired private OrdenCompraRepository ordenCompraRepository;
    @Autowired private TurnoCajaRepository turnoCajaRepository;

    private Empresa empA, empB;
    private Producto producto;
    private Bodega bodegaA, otraBodegaA;
    private String dueno, admin, editor, lector, cajero, duenoB, soporte;

    @BeforeEach
    void setUp() {
        empA = empresa("inv-vis-a", "PYME");
        empB = empresa("inv-vis-b", "PYME");
        Rol rol = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        dueno = miembro("inv-dueno@test.cr", "PROPIETARIO", rol, empA);
        admin = miembro("inv-admin@test.cr", "ADMIN", rol, empA);
        editor = miembro("inv-editor@test.cr", "EDITOR", rol, empA);
        lector = miembro("inv-lector@test.cr", "LECTOR", rol, empA);
        cajero = miembro("inv-cajero@test.cr", "CAJERO", rol, empA);
        duenoB = miembro("inv-dueno-b@test.cr", "PROPIETARIO", rol, empB);
        soporte = "Bearer " + jwtUtil.generateImpersonationToken(adminUser.getCorreo(), adminUser.getId(),
            Constants.ROL_EMPRENDEDOR, empA.getId(), empA.getSlug(), adminUser.getId(), adminUser.getCorreo());
        bodegaA = bodega("Central", empA);
        otraBodegaA = bodega("Norte", empA);
        producto = producto(bodegaA);
    }

    @AfterEach
    void tearDown() {
        ordenCompraRepository.deleteAll();
        proveedorRepository.deleteAll();
        turnoCajaRepository.deleteAll();
        productoRepository.deleteAll();
        categoriaRepository.deleteAll();
        bodegaRepository.deleteAll();
        miembroEmpresaRepository.deleteAll();
        usuarioRepository.findAll().forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    @Test
    void sinConfigurarElEquipoVeLoMismoQueElDueno() throws Exception {
        for (String t : List.of(dueno, editor, lector, cajero)) {
            JsonNode p = primerProducto(t);
            assertThat(p.has("bodega") && p.has("stockActual") && p.has("precioCompra")).isTrue();
        }
    }

    @Test
    void conTodoOcultoElEquipoNoRecibeLosDatosYElDuenoYSoporteSi() throws Exception {
        assertThat(estado(config(OCULTAR_TODO), dueno)).isEqualTo(200);
        for (String t : List.of(admin, editor, lector)) {
            for (String ruta : List.of("/api/productos/admin/todos", "/api/productos/buscar?q=Taza",
                    "/api/productos/" + producto.getId())) {
                String cuerpo = cuerpo(get(ruta), t);
                assertThat(cuerpo).as(ruta).contains("Taza")
                    .doesNotContain("\"precioCompra\"", "\"stockActual\"", "\"stockDisponible\"");
            }
            JsonNode p = primerProducto(t);
            assertThat(p.has("bodega") || p.has("stock")).isFalse();
            assertThat(estado(get("/api/stock/movimientos/" + producto.getId()), t)).isEqualTo(403);
            assertThat(estado(get("/api/productos/" + producto.getId() + "/kardex"), t)).isEqualTo(403);
        }
        assertThat(cuerpo(get("/api/productos/buscar?q=Taza"), cajero))
            .doesNotContain("\"precioCompra\"", "\"stockActual\"", "\"bodega\"");
        for (String t : List.of(dueno, soporte, adminToken)) {
            assertThat(cuerpo(get("/api/productos/" + producto.getId()), t))
                .contains("\"precioCompra\":600", "\"stockActual\":7", "\"bodega\"");
        }
    }

    @Test
    void cadaDatoSeOcultaPorSeparado() throws Exception {
        estado(config("{\"bodega\":true,\"existencias\":true,\"costos\":false}"), dueno);
        JsonNode p = primerProducto(editor);
        assertThat(p.has("precioCompra")).isFalse();
        assertThat(p.has("bodega") && p.has("stockActual")).isTrue();
    }

    @Test
    void soloElDuenoOSoporteConEscrituraConfiguran() throws Exception {
        for (String t : List.of(admin, editor, lector, cajero, soporte)) {
            assertThat(estado(config(OCULTAR_TODO), t)).isEqualTo(403);
        }
        assertThat(cuerpo(get(CONFIG), editor)).contains("\"puedeConfigurar\":false").doesNotContain("\"empleado\"");
        assertThat(cuerpo(get(CONFIG), dueno)).contains("\"puedeConfigurar\":true", "\"empleado\"");
        String soporteEscritura = "Bearer " + jwtUtil.generateImpersonationWriteToken(soporte.substring(7), "prueba");
        assertThat(estado(config(OCULTAR_TODO), soporteEscritura)).isEqualTo(200);
    }

    @Test
    void otroNegocioNoCambiaNiVeLoDeEste() throws Exception {
        assertThat(estado(config(OCULTAR_TODO), duenoB)).isEqualTo(200);
        assertThat(primerProducto(editor).has("precioCompra")).isTrue();
        assertThat(cuerpo(get("/api/productos/admin/todos"), duenoB)).doesNotContain("Taza");
        // Producto de otro negocio: 404 como inexistente, no se revela que existe.
        assertThat(estado(get("/api/stock/movimientos/" + producto.getId()), duenoB)).isEqualTo(404);
    }

    @Test
    void alBajarAEmprendedorLoOcultoSigueOculto() throws Exception {
        assertThat(estado(config("{\"bodega\":true,\"existencias\":true,\"costos\":false}"), dueno)).isEqualTo(200);
        Empresa bajada = empresaRepository.findById(empA.getId()).orElseThrow();
        bajada.setPlanSaas("EMPRENDEDOR");
        empresaRepository.saveAndFlush(bajada);

        JsonNode p = primerProducto(editor);
        assertThat(p.has("precioCompra")).isFalse();
        assertThat(p.has("bodega") && p.has("stockActual")).isTrue();
        assertThat(primerProducto(dueno).has("precioCompra")).isTrue();
        assertThat(estado(config(OCULTAR_TODO), dueno)).isEqualTo(403);
        assertThat(cuerpo(get(CONFIG), dueno)).contains("\"disponible\":false");
    }

    @Test
    void elHistorialDeCostosRespetaElOcultoYNoMuestraCeroSiNoHuboPrecio() throws Exception {
        Proveedor proveedor = new Proveedor();
        proveedor.setNombre("Proveedor Vis");
        proveedor.setEstado(Constants.ESTADO_ACTIVO);
        proveedor.setEmpresa(empA);
        proveedor = proveedorRepository.saveAndFlush(proveedor);
        OrdenCompra orden = new OrdenCompra();
        orden.setNumeroOrden("OC-VIS-1");
        orden.setProveedor(proveedor);
        orden.setEmpresa(empA);
        for (int precio : new int[] {450, 0}) {
            OrdenCompraItem item = new OrdenCompraItem();
            item.setOrden(orden);
            item.setProducto(producto);
            item.setCantidad(1);
            item.setPrecioUnitario(precio);
            orden.getItems().add(item);
        }
        ordenCompraRepository.saveAndFlush(orden);
        String ruta = "/api/proveedores/" + proveedor.getId() + "/historial-costos";

        JsonNode filas = JSON.readTree(cuerpo(get(ruta), dueno)).path("data");
        assertThat(filas).hasSize(2);
        assertThat(filas.findValues("precioUnitario").stream().filter(JsonNode::isNumber).map(JsonNode::asInt))
            .containsExactly(450);

        estado(config(OCULTAR_TODO), dueno);
        assertThat(cuerpo(get(ruta), editor)).contains("OC-VIS-1").doesNotContain("precioUnitario");
    }

    @Test
    void sinVerExistenciasElErrorDeCajaNoDiceCuantoHay() throws Exception {
        for (String correo : List.of("inv-dueno@test.cr", "inv-cajero@test.cr")) {
            TurnoCaja turno = new TurnoCaja();
            turno.setUsuario(usuarioRepository.findAll().stream()
                .filter(u -> correo.equals(u.getCorreo())).findFirst().orElseThrow());
            turno.setEmpresa(empA);
            turnoCajaRepository.saveAndFlush(turno);
        }
        estado(config(OCULTAR_TODO), dueno);
        String venta = "{\"metodoPago\":\"EFECTIVO\",\"montoRecibido\":100000,\"descuentoGlobal\":0,\"bodegaId\":"
            + bodegaA.getId() + ",\"items\":[{\"productoId\":" + producto.getId()
            + ",\"cantidad\":50,\"precioUnitario\":1000}]}";

        assertThat(cuerpo(post("/api/pos/venta").contentType(MediaType.APPLICATION_JSON).content(venta), cajero))
            .contains("Stock insuficiente").doesNotContain("Disponible");
        assertThat(cuerpo(post("/api/pos/venta").contentType(MediaType.APPLICATION_JSON).content(venta), dueno))
            .contains("Stock insuficiente", "Disponible: 7");
    }

    @Test
    void editarSinVerNoPisaCostoExistenciasNiBodega() throws Exception {
        estado(config(OCULTAR_TODO), dueno);
        String cambio = "{\"nombreProducto\":\"Taza nueva\",\"precioCompra\":0,\"precioVenta\":1200,"
            + "\"stockActual\":0,\"stockBase\":7,\"bodegaId\":" + otraBodegaA.getId() + "}";
        assertThat(estado(put("/api/productos/" + producto.getId())
            .contentType(MediaType.APPLICATION_JSON).content(cambio), editor)).isEqualTo(200);
        Producto guardado = productoRepository.findById(producto.getId()).orElseThrow();
        assertThat(guardado.getNombreProducto()).isEqualTo("Taza nueva");
        assertThat(guardado.getPrecioCompra()).isEqualTo(600);
        assertThat(guardado.getStockActual()).isEqualTo(7);
        assertThat(guardado.getBodega().getId()).isEqualTo(bodegaA.getId());
    }

    @Test
    void elDuenoCambiaLaBodegaDelProducto() throws Exception {
        String cambio = "{\"nombreProducto\":\"Taza\",\"precioCompra\":600,\"precioVenta\":1000,\"bodegaId\":"
            + otraBodegaA.getId() + "}";
        assertThat(estado(put("/api/productos/" + producto.getId())
            .contentType(MediaType.APPLICATION_JSON).content(cambio), dueno)).isEqualTo(200);
        assertThat(productoRepository.findById(producto.getId()).orElseThrow().getBodega().getId())
            .isEqualTo(otraBodegaA.getId());
    }

    @Test
    void enElCatalogoPublicoElEquipoNoRecibeLosUmbralesDeStock() throws Exception {
        producto.setVisibleCatalogo(true);
        productoRepository.saveAndFlush(producto);
        estado(config(OCULTAR_TODO), dueno);
        assertThat(cuerpo(get("/api/productos/" + producto.getId()), editor))
            .contains("Taza").doesNotContain("\"stockMinimo\"", "\"stockMaximo\"", "\"precioCompra\"");
        assertThat(cuerpo(get("/api/productos/" + producto.getId()), dueno)).contains("\"stockMinimo\"");
    }

    @Test
    void sinVerExistenciasNoSeArchivaSegunEllas() throws Exception {
        producto.setStockActual(0);
        productoRepository.saveAndFlush(producto);
        estado(config(OCULTAR_TODO), dueno);
        assertThat(estado(post("/api/productos/archivar-sin-stock"), editor)).isEqualTo(403);
        assertThat(productoRepository.findById(producto.getId()).orElseThrow().getEstado())
            .isEqualTo(Constants.ESTADO_ACTIVO);
        assertThat(estado(post("/api/productos/archivar-sin-stock"), dueno)).isEqualTo(200);
    }

    private static MockHttpServletRequestBuilder config(String body) {
        return put(CONFIG).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private int estado(MockHttpServletRequestBuilder b, String token) throws Exception {
        return mockMvc.perform(b.header("Authorization", token)).andReturn().getResponse().getStatus();
    }

    private String cuerpo(MockHttpServletRequestBuilder b, String token) throws Exception {
        return mockMvc.perform(b.header("Authorization", token)).andReturn().getResponse().getContentAsString();
    }

    private JsonNode primerProducto(String token) throws Exception {
        return JSON.readTree(cuerpo(get("/api/productos/admin/todos"), token)).path("data").path("content").path(0);
    }

    private Empresa empresa(String slug, String plan) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(slug); e.setNombreComercial(slug); e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr"); e.setEstadoEmpresa("ACTIVO"); e.setFechaRegistro(LocalDateTime.now());
        e.setPlanSaas(plan);
        return empresaRepository.saveAndFlush(e);
    }

    private String miembro(String correo, String rolEquipo, Rol rol, Empresa emp) {
        Usuario u = crearUsuario(correo, rolEquipo, rol);
        u.setEmpresa(emp);
        u = usuarioRepository.saveAndFlush(u);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(u, emp, rolEquipo));
        return "Bearer " + jwtUtil.generateToken(u.getCorreo(), u.getId(), Constants.ROL_EMPRENDEDOR, emp.getId(), emp.getSlug());
    }

    private Bodega bodega(String nombre, Empresa emp) {
        Bodega b = new Bodega();
        b.setNombreBodega(nombre);
        b.setDireccionExacta("Calle 1");
        b.setTelefono("00000008");
        b.setCorreoContacto("bodega-inv@test.cr");
        b.setEncargadoNombre("Encargado");
        b.setCapacidadMaxima(100);
        b.setProvincia("San José");
        b.setCanton("Escazú");
        b.setAdminCliente(adminUser);
        b.setEmpresa(emp);
        b.setEstado(Constants.ESTADO_ACTIVO);
        return bodegaRepository.saveAndFlush(b);
    }

    private Producto producto(Bodega b) {
        Categoria c = new Categoria();
        c.setNombreCategoria("Cat-Inv-Vis");
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        Producto p = new Producto();
        p.setNombreProducto("Taza");
        p.setSku("INV-VIS-1");
        p.setPrecioVenta(1000);
        p.setPrecioCompra(600);
        p.setStockActual(7);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(false);
        p.setCategoria(categoriaRepository.saveAndFlush(c));
        p.setEmpresa(empA);
        p.setBodega(b);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }
}
