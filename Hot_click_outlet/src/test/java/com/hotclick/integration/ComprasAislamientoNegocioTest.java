package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.OrdenCompra;
import com.hotclick.model.OrdenCompraItem;
import com.hotclick.model.Plan;
import com.hotclick.model.Producto;
import com.hotclick.model.Proveedor;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MovimientoStockRepository;
import com.hotclick.repository.OrdenCompraRepository;
import com.hotclick.repository.PlanRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.ProveedorRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Las órdenes de compra son del negocio de la sesión: proveedor y productos también. Lo ajeno responde igual que
 * lo inexistente (404) y no deja rastro; el ADMIN de plataforma conserva su acceso a las órdenes de cualquier negocio.
 */
@DisplayName("[SEGURIDAD] Compras: proveedor, productos y órdenes del negocio de la sesión")
class ComprasAislamientoNegocioTest extends BaseIntegrationTest {

    private static final long ID_INEXISTENTE = 999_999_999L;
    private static final int STOCK_INICIAL = 5;

    @Autowired private EmpresaRepository         empresaRepository;
    @Autowired private PlanRepository            planRepository;
    @Autowired private OrdenCompraRepository     ordenCompraRepository;
    @Autowired private ProveedorRepository       proveedorRepository;
    @Autowired private ProductoRepository        productoRepository;
    @Autowired private BodegaRepository          bodegaRepository;
    @Autowired private CategoriaRepository       categoriaRepository;
    @Autowired private MovimientoStockRepository movimientoStockRepository;

    private Plan plan;
    private Negocio a;
    private Negocio b;

    private record Negocio(Empresa empresa, Usuario dueno, Proveedor proveedor, Producto producto,
                           Categoria categoria, Bodega bodega, String token) {}

    @BeforeEach
    void setUp() {
        Plan p = new Plan();
        p.setNombre("COMPRAS_ISO_" + System.nanoTime());
        p.setComisionPorcentaje(new BigDecimal("9"));
        p.setTieneCompras(true);
        plan = planRepository.saveAndFlush(p);
        a = crearNegocio("alfa");
        b = crearNegocio("beta");
    }

    @AfterEach
    void tearDown() {
        ordenCompraRepository.deleteAll();
        movimientoStockRepository.deleteAll();
        for (Negocio n : List.of(a, b)) {
            productoRepository.deleteById(n.producto().getId());
            bodegaRepository.deleteById(n.bodega().getId());
            categoriaRepository.deleteById(n.categoria().getId());
            proveedorRepository.deleteById(n.proveedor().getId());
            n.dueno().setEmpresa(null);
            usuarioRepository.save(n.dueno());
            empresaRepository.deleteById(n.empresa().getId());
        }
        planRepository.deleteById(plan.getId());
    }

    // ── Crear ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Crear con un producto de otro negocio → 404 y no se guarda nada")
    void crearConProductoAjeno() throws Exception {
        MvcResult r = crear(a, a.proveedor().getId(), b.producto().getId());

        assertThat(r.getResponse().getStatus()).isEqualTo(404);
        assertThat(cuerpo(r)).doesNotContain(b.producto().getNombreProducto());
        assertThat(ordenCompraRepository.count()).isZero();
    }

    @Test
    @DisplayName("Crear con un proveedor de otro negocio → 404, sin mostrar su nombre ni guardar nada")
    void crearConProveedorAjeno() throws Exception {
        MvcResult r = crear(a, b.proveedor().getId(), a.producto().getId());

        assertThat(r.getResponse().getStatus()).isEqualTo(404);
        assertThat(cuerpo(r)).doesNotContain(b.proveedor().getNombre());
        assertThat(ordenCompraRepository.count()).isZero();
    }

    @Test
    @DisplayName("Crear mezclando un producto propio y uno ajeno → 404 y no se guarda nada")
    void crearMezclandoPropioYAjeno() throws Exception {
        MvcResult r = crear(a, a.proveedor().getId(), a.producto().getId(), b.producto().getId());

        assertThat(r.getResponse().getStatus()).isEqualTo(404);
        assertThat(ordenCompraRepository.count()).isZero();
    }

    @Test
    @DisplayName("Ajeno e inexistente responden igual (producto y proveedor)")
    void crearAjenoIgualQueInexistente() throws Exception {
        MvcResult prodAjeno = crear(a, a.proveedor().getId(), b.producto().getId());
        MvcResult prodNada = crear(a, a.proveedor().getId(), ID_INEXISTENTE);
        MvcResult provAjeno = crear(a, b.proveedor().getId(), a.producto().getId());
        MvcResult provNada = crear(a, ID_INEXISTENTE, a.producto().getId());

        igualesY404(prodAjeno, prodNada);
        igualesY404(provAjeno, provNada);
        assertThat(ordenCompraRepository.count()).isZero();
    }

    @Test
    @DisplayName("Crear y recibir por la API solo mueve el inventario y el historial del propio negocio")
    void crearYRecibirSoloAlcanzaLoPropio() throws Exception {
        MvcResult r = crear(a, b.proveedor().getId(), b.producto().getId());
        if (r.getResponse().getStatus() == 200) {
            OrdenCompra o = ordenCompraRepository.findByEmpresaIdConDetalles(a.empresa().getId()).get(0);
            recibir(a.token(), o.getId(), o.getItems().get(0).getId(), 3);
        }

        assertThat(stock(b)).isEqualTo(STOCK_INICIAL);
        assertThat(mockMvc.perform(get("/api/proveedores/" + b.proveedor().getId() + "/historial-costos")
                .header("Authorization", b.token()))
            .andReturn().getResponse().getContentAsString()).contains("\"data\":[]");
    }

    @Test
    @DisplayName("Crear con lo propio sigue funcionando y recibir suma al stock propio")
    void crearYRecibirPropio() throws Exception {
        assertThat(crear(a, a.proveedor().getId(), a.producto().getId()).getResponse().getStatus()).isEqualTo(200);
        OrdenCompra o = ordenCompraRepository.findByEmpresaIdConDetalles(a.empresa().getId()).get(0);

        assertThat(recibir(a.token(), o.getId(), o.getItems().get(0).getId(), 3).getResponse().getStatus())
            .isEqualTo(200);
        assertThat(stock(a)).isEqualTo(STOCK_INICIAL + 3);
        assertThat(stock(b)).isEqualTo(STOCK_INICIAL);
    }

    // ── Recibir órdenes guardadas con datos de otro negocio ───────────────────

    @Test
    @DisplayName("Recibir una orden guardada con un producto ajeno → 404 y ningún stock cambia")
    void recibirOrdenCruzadaPorProducto() throws Exception {
        OrdenCompra o = ordenGuardada(a, a.proveedor(), a.producto(), b.producto());
        Long itemPropio = o.getItems().get(0).getId();
        Long itemAjeno = o.getItems().get(1).getId();

        for (Long item : List.of(itemAjeno, itemPropio)) {
            assertThat(recibir(a.token(), o.getId(), item, 2).getResponse().getStatus()).isEqualTo(404);
        }
        assertThat(recibir(adminToken, o.getId(), itemAjeno, 2).getResponse().getStatus()).isEqualTo(404);

        assertThat(stock(a)).isEqualTo(STOCK_INICIAL);
        assertThat(stock(b)).isEqualTo(STOCK_INICIAL);
        assertThat(estado(o)).isEqualTo("PENDIENTE");
    }

    @Test
    @DisplayName("Recibir una orden guardada con un proveedor ajeno → 404; se puede cancelar")
    void recibirOrdenCruzadaPorProveedor() throws Exception {
        OrdenCompra o = ordenGuardada(a, b.proveedor(), a.producto());

        assertThat(recibir(a.token(), o.getId(), o.getItems().get(0).getId(), 2).getResponse().getStatus())
            .isEqualTo(404);
        assertThat(stock(a)).isEqualTo(STOCK_INICIAL);
        assertThat(enviar(put("/api/compras/" + o.getId() + "/cancelar"), a.token()).getResponse().getStatus())
            .isEqualTo(200);
    }

    // ── Orden de otro negocio ─────────────────────────────────────────────────

    @Test
    @DisplayName("Ver, recibir y cancelar una orden ajena responde igual que una inexistente y no la cambia")
    void ordenAjenaIgualQueInexistente() throws Exception {
        OrdenCompra o = ordenGuardada(b, b.proveedor(), b.producto());
        Long item = o.getItems().get(0).getId();

        igualesY404(enviar(get("/api/compras/" + o.getId()), a.token()),
            enviar(get("/api/compras/" + ID_INEXISTENTE), a.token()));
        igualesY404(recibir(a.token(), o.getId(), item, 2), recibir(a.token(), ID_INEXISTENTE, item, 2));
        igualesY404(enviar(put("/api/compras/" + o.getId() + "/cancelar"), a.token()),
            enviar(put("/api/compras/" + ID_INEXISTENTE + "/cancelar"), a.token()));

        assertThat(estado(o)).isEqualTo("PENDIENTE");
        assertThat(stock(b)).isEqualTo(STOCK_INICIAL);
    }

    @Test
    @DisplayName("El ADMIN de plataforma sigue pudiendo ver, recibir y cancelar órdenes de un negocio")
    void adminConservaAcceso() throws Exception {
        OrdenCompra o = ordenGuardada(a, a.proveedor(), a.producto());
        OrdenCompra otra = ordenGuardada(a, a.proveedor(), a.producto());

        assertThat(enviar(get("/api/compras/" + o.getId()), adminToken).getResponse().getStatus()).isEqualTo(200);
        assertThat(recibir(adminToken, o.getId(), o.getItems().get(0).getId(), 2).getResponse().getStatus())
            .isEqualTo(200);
        assertThat(enviar(put("/api/compras/" + otra.getId() + "/cancelar"), adminToken).getResponse().getStatus())
            .isEqualTo(200);
        assertThat(stock(a)).isEqualTo(STOCK_INICIAL + 2);
    }

    // ── Historial de costos ───────────────────────────────────────────────────

    @Test
    @DisplayName("Historial de costos: solo las órdenes del negocio dueño del proveedor")
    void historialSoloDelNegocioDelProveedor() throws Exception {
        ordenGuardada(a, a.proveedor(), a.producto());
        ordenGuardada(b, a.proveedor(), b.producto()); // dato cruzado guardado antes de validar el alta

        for (String token : List.of(a.token(), adminToken)) {
            MvcResult r = enviar(get("/api/proveedores/" + a.proveedor().getId() + "/historial-costos"), token);
            assertThat(cuerpo(r))
                .contains(a.producto().getNombreProducto())
                .doesNotContain(b.producto().getNombreProducto());
        }
    }

    @Test
    @DisplayName("Historial de costos de un proveedor sin negocio: el ADMIN sigue viendo sus órdenes")
    void historialDeProveedorSinNegocio() throws Exception {
        Proveedor p = new Proveedor();
        p.setNombre("Proveedor de plataforma");
        p = proveedorRepository.saveAndFlush(p);
        ordenGuardada(a, p, a.producto());

        MvcResult r = enviar(get("/api/proveedores/" + p.getId() + "/historial-costos"), adminToken);

        assertThat(cuerpo(r)).contains(a.producto().getNombreProducto());
        ordenCompraRepository.deleteAll();
        proveedorRepository.deleteById(p.getId());
    }

    // ── Apoyo ─────────────────────────────────────────────────────────────────

    private MvcResult enviar(MockHttpServletRequestBuilder req, String token) throws Exception {
        return mockMvc.perform(req.header("Authorization", token)).andReturn();
    }

    private MvcResult crear(Negocio sesion, Long proveedorId, Long... productos) throws Exception {
        List<String> items = new ArrayList<>();
        for (Long id : productos) items.add("{\"productoId\":" + id + ",\"cantidad\":3,\"precioUnitario\":7000}");
        String body = "{\"proveedorId\":" + proveedorId + ",\"items\":[" + String.join(",", items) + "]}";
        return enviar(post("/api/compras").contentType(MediaType.APPLICATION_JSON).content(body), sesion.token());
    }

    private MvcResult recibir(String token, Long ordenId, Long itemId, int cantidad) throws Exception {
        String body = "{\"items\":[{\"itemId\":" + itemId + ",\"cantidadRecibida\":" + cantidad + "}]}";
        return enviar(put("/api/compras/" + ordenId + "/recibir")
            .contentType(MediaType.APPLICATION_JSON).content(body), token);
    }

    private static String cuerpo(MvcResult r) throws Exception {
        return r.getResponse().getContentAsString().replaceAll("\"timestamp\":\"[^\"]*\"", "");
    }

    private static void igualesY404(MvcResult ajeno, MvcResult inexistente) throws Exception {
        assertThat(ajeno.getResponse().getStatus()).isEqualTo(404);
        assertThat(inexistente.getResponse().getStatus()).isEqualTo(404);
        assertThat(cuerpo(ajeno)).isEqualTo(cuerpo(inexistente));
    }

    private int stock(Negocio n) {
        return productoRepository.findById(n.producto().getId()).orElseThrow().getStockActual();
    }

    private String estado(OrdenCompra o) {
        return ordenCompraRepository.findById(o.getId()).orElseThrow().getEstado();
    }

    /** Inserta la orden directo en la base, sin pasar por las validaciones del alta. */
    private OrdenCompra ordenGuardada(Negocio dueno, Proveedor proveedor, Producto... productos) {
        OrdenCompra o = new OrdenCompra();
        o.setNumeroOrden("OC-I" + (System.nanoTime() % 1_000_000_000L));
        o.setEmpresa(dueno.empresa());
        o.setUsuario(dueno.dueno());
        o.setProveedor(proveedor);
        for (Producto p : productos) {
            OrdenCompraItem i = new OrdenCompraItem();
            i.setOrden(o);
            i.setProducto(p);
            i.setCantidad(2);
            i.setPrecioUnitario(7000);
            o.getItems().add(i);
        }
        return ordenCompraRepository.saveAndFlush(o);
    }

    private Negocio crearNegocio(String nombre) {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        String slug = "compras-iso-" + nombre + "-" + System.nanoTime();

        Empresa e = new Empresa();
        e.setNombreEmpresa("Compras " + nombre);
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setEstadoPlan("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        e.setPlan(plan);
        e = empresaRepository.saveAndFlush(e);

        Usuario dueno = crearUsuario("compras-iso-" + nombre + "@test.cr", "Dueno " + nombre, rolEmp);
        dueno.setEmpresa(e);
        dueno = usuarioRepository.saveAndFlush(dueno);

        Proveedor prov = new Proveedor();
        prov.setNombre("Proveedor privado " + nombre);
        prov.setEmpresa(e);
        prov = proveedorRepository.saveAndFlush(prov);

        Categoria c = new Categoria();
        c.setNombreCategoria("Cat-" + slug);
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(dueno);
        c = categoriaRepository.saveAndFlush(c);

        Bodega bod = new Bodega();
        bod.setNombreBodega("Bodega " + nombre);
        bod.setDireccionExacta("Calle 1");
        bod.setTelefono("00000004");
        bod.setAdminCliente(dueno);
        bod.setEmpresa(e);
        bod.setEstado(Constants.ESTADO_ACTIVO);
        bod.setFechaCreacion(LocalDateTime.now());
        bod = bodegaRepository.saveAndFlush(bod);

        Producto pr = new Producto();
        pr.setNombreProducto("Producto privado " + nombre);
        pr.setSku("SKU-ISO-" + nombre + "-" + System.nanoTime());
        pr.setPrecioVenta(10000);
        pr.setPrecioCompra(7000);
        pr.setStockActual(STOCK_INICIAL);
        pr.setStockMinimo(1);
        pr.setEstado(Constants.ESTADO_ACTIVO);
        pr.setCategoria(c);
        pr.setEmpresa(e);
        pr.setBodega(bod);
        pr.setAdminCliente(dueno);
        pr.setFechaCreacion(LocalDateTime.now());
        pr = productoRepository.saveAndFlush(pr);

        String token = "Bearer " + jwtUtil.generateToken(
            dueno.getCorreo(), dueno.getId(), Constants.ROL_EMPRENDEDOR, e.getId(), e.getSlug());
        return new Negocio(e, dueno, prov, pr, c, bod, token);
    }
}
