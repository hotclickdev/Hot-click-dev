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

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regresión patrón LAZY (QA 2026-12-11): {@code /api/compras} serializaba la entidad {@code OrdenCompra}.
 * Con {@code open-in-view=false}, {@code usuario.roles} y el {@code proveedor} LAZY hacían que Jackson
 * fallara después del {@code return}: 500 en GET, PUT y — lo grave — en el POST, que ya había guardado la
 * orden (el cliente reintenta y la duplica). Ahora responde un DTO sin la entidad {@code Usuario}.
 */
@DisplayName("[REGRESION LAZY] /api/compras responde con DTO, sin 500 y sin exponer Usuario")
class ComprasApiRespuestaDtoTest extends BaseIntegrationTest {

    private static final String NOTA_INTERNA = "NOTA-INTERNA-COMPRAS-NO-DEBE-SALIR";

    @Autowired private EmpresaRepository     empresaRepository;
    @Autowired private PlanRepository        planRepository;
    @Autowired private OrdenCompraRepository ordenCompraRepository;
    @Autowired private ProveedorRepository   proveedorRepository;
    @Autowired private ProductoRepository    productoRepository;
    @Autowired private BodegaRepository      bodegaRepository;
    @Autowired private CategoriaRepository   categoriaRepository;

    private Plan      plan;
    private Empresa   empresa;
    private Usuario   dueno;
    private Proveedor proveedor;
    private Producto  producto;
    private Bodega    bodega;
    private Categoria categoria;
    private String    token;

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        String slug = "compras-dto-" + System.nanoTime();

        Plan p = new Plan();
        p.setNombre("COMPRAS_" + slug);
        p.setComisionPorcentaje(new BigDecimal("9"));
        p.setTieneCompras(true);
        plan = planRepository.saveAndFlush(p);

        Empresa e = new Empresa();
        e.setNombreEmpresa("Compras DTO");
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setEstadoPlan("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        e.setPlan(plan);
        empresa = empresaRepository.saveAndFlush(e);

        dueno = crearUsuario(slug + "-dueno@test.cr", "Duena", rolEmp);
        dueno.setEmpresa(empresa);
        dueno.setNotasInternas(NOTA_INTERNA);
        dueno = usuarioRepository.saveAndFlush(dueno);

        Proveedor prov = new Proveedor();
        prov.setNombre("Proveedor PRUEBA");
        prov.setEmpresa(empresa);
        proveedor = proveedorRepository.saveAndFlush(prov);

        Categoria c = new Categoria();
        c.setNombreCategoria("Cat-Compras-" + slug);
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(dueno);
        categoria = categoriaRepository.saveAndFlush(c);

        Bodega b = new Bodega();
        b.setNombreBodega("Bodega Compras");
        b.setDireccionExacta("Calle Compras 1");
        b.setTelefono("00000004");
        b.setAdminCliente(dueno);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        b.setFechaCreacion(LocalDateTime.now());
        bodega = bodegaRepository.saveAndFlush(b);

        Producto pr = new Producto();
        pr.setNombreProducto("Taza PRUEBA compras");
        pr.setSku("SKU-COMPRAS-" + System.nanoTime());
        pr.setPrecioVenta(10000);
        pr.setPrecioCompra(7000);
        pr.setStockActual(5);
        pr.setStockMinimo(1);
        pr.setEstado(Constants.ESTADO_ACTIVO);
        pr.setCategoria(categoria);
        pr.setEmpresa(empresa);
        pr.setBodega(bodega);
        pr.setAdminCliente(dueno);
        pr.setFechaCreacion(LocalDateTime.now());
        producto = productoRepository.saveAndFlush(pr);

        token = "Bearer " + jwtUtil.generateToken(
            dueno.getCorreo(), dueno.getId(), Constants.ROL_EMPRENDEDOR, empresa.getId(), empresa.getSlug());
    }

    @AfterEach
    void tearDown() {
        ordenCompraRepository.deleteAll(ordenCompraRepository.findByEmpresaIdConDetalles(empresa.getId()));
        productoRepository.deleteById(producto.getId());
        bodegaRepository.deleteById(bodega.getId());
        categoriaRepository.deleteById(categoria.getId());
        proveedorRepository.deleteById(proveedor.getId());
        dueno.setEmpresa(null);
        usuarioRepository.save(dueno);
        empresaRepository.deleteById(empresa.getId());
        planRepository.deleteById(plan.getId());
    }

    private OrdenCompra ordenGuardada() {
        OrdenCompra o = new OrdenCompra();
        o.setNumeroOrden("OC-T" + (System.nanoTime() % 1_000_000_000L));
        o.setEmpresa(empresa);
        o.setUsuario(dueno);
        o.setProveedor(proveedor);
        o.setTotal(14000);
        OrdenCompraItem i = new OrdenCompraItem();
        i.setOrden(o);
        i.setProducto(producto);
        i.setCantidad(2);
        i.setPrecioUnitario(7000);
        o.getItems().add(i);
        return ordenCompraRepository.saveAndFlush(o);
    }

    private static void sinDatosDelUsuario(String cuerpo, Usuario u) {
        assertThat(cuerpo)
            .doesNotContain(NOTA_INTERNA)
            .doesNotContain(u.getCorreo())
            .doesNotContain("\"roles\"")
            .doesNotContain("clerkUserId")
            .doesNotContain("intentosFallidos");
        if (u.getIdentificacion() != null) assertThat(cuerpo).doesNotContain(u.getIdentificacion());
    }

    @Test
    @DisplayName("POST crea la orden → 200 con el DTO y una sola fila guardada")
    void crearResponde200SinDuplicar() throws Exception {
        String body = "{\"proveedorId\":" + proveedor.getId() + ",\"notas\":\"PRUEBA QA-C\",\"items\":[{\"productoId\":"
            + producto.getId() + ",\"cantidad\":3,\"precioUnitario\":7000}]}";

        MvcResult r = mockMvc.perform(post("/api/compras").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.numeroOrden").exists())
            .andExpect(jsonPath("$.data.estado").value("PENDIENTE"))
            .andExpect(jsonPath("$.data.total").value(21000))
            .andExpect(jsonPath("$.data.proveedor.nombre").value("Proveedor PRUEBA"))
            .andExpect(jsonPath("$.data.usuario.nombre").value("Duena"))
            .andExpect(jsonPath("$.data.items[0].cantidad").value(3))
            .andExpect(jsonPath("$.data.items[0].producto.nombreProducto").value("Taza PRUEBA compras"))
            .andReturn();

        sinDatosDelUsuario(r.getResponse().getContentAsString(), dueno);
        assertThat(ordenCompraRepository.findByEmpresaIdConDetalles(empresa.getId())).hasSize(1);
    }

    @Test
    @DisplayName("GET lista y GET por id con una orden → 200 con el DTO")
    void listarYObtenerResponden200() throws Exception {
        OrdenCompra o = ordenGuardada();

        MvcResult r = mockMvc.perform(get("/api/compras").header("Authorization", token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].usuario.nombre").value("Duena"))
            .andExpect(jsonPath("$.data[0].proveedor.nombre").value("Proveedor PRUEBA"))
            .andExpect(jsonPath("$.data[0].items[0].cantidadRecibida").value(0))
            .andReturn();
        sinDatosDelUsuario(r.getResponse().getContentAsString(), dueno);

        mockMvc.perform(get("/api/compras/" + o.getId()).header("Authorization", token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").value(o.getId()))
            .andExpect(jsonPath("$.data.items[0].producto.nombreProducto").value("Taza PRUEBA compras"));
    }

    @Test
    @DisplayName("PUT recibir → 200 y la orden queda RECIBIDA")
    void recibirResponde200() throws Exception {
        OrdenCompra o = ordenGuardada();
        Long itemId = o.getItems().get(0).getId();
        String body = "{\"items\":[{\"itemId\":" + itemId + ",\"cantidadRecibida\":2}]}";

        mockMvc.perform(put("/api/compras/" + o.getId() + "/recibir").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.estado").value("RECIBIDA"))
            .andExpect(jsonPath("$.data.usuario.nombre").value("Duena"));
    }

    @Test
    @DisplayName("PUT cancelar → 200 con proveedor e items (antes: findById simple y 500)")
    void cancelarResponde200() throws Exception {
        OrdenCompra o = ordenGuardada();

        mockMvc.perform(put("/api/compras/" + o.getId() + "/cancelar").header("Authorization", token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.estado").value("CANCELADA"))
            .andExpect(jsonPath("$.data.proveedor.nombre").value("Proveedor PRUEBA"))
            .andExpect(jsonPath("$.data.items.length()").value(1));
    }
}
