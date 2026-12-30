package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Cotizacion;
import com.hotclick.model.CotizacionCliente;
import com.hotclick.model.CotizacionItem;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.model.PublicacionFacebook;
import com.hotclick.model.Rol;
import com.hotclick.model.SolicitudGarantia;
import com.hotclick.model.Testimonio;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.CotizacionClienteRepository;
import com.hotclick.repository.CotizacionRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.repository.PublicacionFacebookRepository;
import com.hotclick.repository.SolicitudGarantiaRepository;
import com.hotclick.repository.TestimonioRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regresión patrón LAZY (QA 2026-12-11, H-79 / B-24): con {@code open-in-view=false} estas rutas devolvían
 * entidades con relaciones LAZY sin cargar y Jackson fallaba después del {@code return} → 500:
 * cotizaciones ({@code empresa}, {@code items}, {@code cliente.empresa}), garantías ({@code usuario},
 * {@code producto}, {@code pedido}), publicaciones FB ({@code producto}) y aprobar/rechazar testimonios
 * ({@code usuario.roles}). Cada prueba crea al menos una fila: con la lista vacía el 500 no se veía.
 */
@DisplayName("[REGRESION LAZY] cotizaciones, garantías, publicaciones FB y testimonios sin 500")
class LazyCotizacionesGarantiasTest extends BaseIntegrationTest {

    private static final String NOTA_INTERNA = "NOTA-INTERNA-LAZY-NO-DEBE-SALIR";

    @Autowired private EmpresaRepository             empresaRepository;
    @Autowired private CotizacionRepository          cotizacionRepository;
    @Autowired private CotizacionClienteRepository   clienteRepository;
    @Autowired private ProductoRepository            productoRepository;
    @Autowired private BodegaRepository              bodegaRepository;
    @Autowired private CategoriaRepository           categoriaRepository;
    @Autowired private SolicitudGarantiaRepository   garantiaRepository;
    @Autowired private PublicacionFacebookRepository publicacionRepository;
    @Autowired private TestimonioRepository          testimonioRepository;

    private Empresa   empresa;
    private Usuario   admin;
    private Usuario   cliente;
    private Categoria categoria;
    private Bodega    bodega;
    private Producto  producto;
    private CotizacionCliente cotCliente;
    private String    tokenAdmin;
    private String    tokenCliente;

    @BeforeEach
    void setUp() {
        Rol rolAdmin = obtenerOCrearRol(Constants.ROL_ADMIN, 1);
        Rol rolEmp   = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        String slug = "lazy-cot-" + System.nanoTime();

        Empresa e = new Empresa();
        e.setNombreEmpresa("Negocio PRUEBA cotizaciones");
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        empresa = empresaRepository.saveAndFlush(e);

        // Prefijos distintos: crearUsuario arma la identificación con los primeros 20 caracteres del correo.
        admin = crearUsuario("adm" + slug + "@test.cr", "Admin", rolAdmin);
        cliente = crearUsuario("cli" + slug + "@test.cr", "Clienta", rolEmp);
        cliente.setNotasInternas(NOTA_INTERNA);
        cliente = usuarioRepository.saveAndFlush(cliente);

        tokenAdmin = "Bearer " + jwtUtil.generateToken(
            admin.getCorreo(), admin.getId(), Constants.ROL_ADMIN, empresa.getId(), empresa.getSlug());
        tokenCliente = tokenPara(cliente, Constants.ROL_EMPRENDEDOR);

        Categoria c = new Categoria();
        c.setNombreCategoria("Cat-Lazy-" + slug);
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(admin);
        categoria = categoriaRepository.saveAndFlush(c);

        Bodega b = new Bodega();
        b.setNombreBodega("Bodega Lazy");
        b.setDireccionExacta("Calle Lazy 1");
        b.setTelefono("00000005");
        b.setAdminCliente(admin);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        b.setFechaCreacion(LocalDateTime.now());
        bodega = bodegaRepository.saveAndFlush(b);

        Producto p = new Producto();
        p.setNombreProducto("Silla PRUEBA lazy");
        p.setSku("SKU-LAZY-" + System.nanoTime());
        p.setPrecioVenta(10000);
        p.setPrecioCompra(7000);
        p.setStockActual(5);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodega);
        p.setAdminCliente(admin);
        p.setFechaCreacion(LocalDateTime.now());
        producto = productoRepository.saveAndFlush(p);

        CotizacionCliente cc = new CotizacionCliente();
        cc.setEmpresa(empresa);
        cc.setNombreComercial("Cliente B2B PRUEBA");
        cotCliente = clienteRepository.saveAndFlush(cc);
    }

    @AfterEach
    void tearDown() {
        testimonioRepository.deleteAll(testimonioRepository.findAll().stream()
            .filter(t -> t.getUsuario() != null && t.getUsuario().getId().equals(cliente.getId())).toList());
        publicacionRepository.deleteAll(publicacionRepository.findAll().stream()
            .filter(x -> producto.getId().equals(x.getProductoId())).toList());
        garantiaRepository.deleteAll(garantiaRepository.findByUsuarioIdActivas(cliente.getId()));
        cotizacionRepository.deleteAll(cotizacionRepository.findB2BByEmpresa(empresa.getId(), null));
        clienteRepository.deleteById(cotCliente.getId());
        productoRepository.deleteById(producto.getId());
        bodegaRepository.deleteById(bodega.getId());
        categoriaRepository.deleteById(categoria.getId());
        empresaRepository.deleteById(empresa.getId());
    }

    private Cotizacion cotizacionGuardada() {
        Cotizacion c = new Cotizacion();
        c.setEmpresa(empresa);
        c.setCliente(cotCliente);
        c.setNumeroCotizacion("COT-T" + (System.nanoTime() % 1_000_000L));
        c.setTokenPublico(UUID.randomUUID());
        CotizacionItem i = new CotizacionItem();
        i.setCotizacion(c);
        i.setProducto(producto);
        i.setNombre("Silla PRUEBA lazy");
        i.setCantidad(2);
        i.setPrecioUnitario(10000);
        c.getItems().add(i);
        return cotizacionRepository.saveAndFlush(c);
    }

    @Test
    @DisplayName("GET /api/cotizaciones con una cotización → 200 (antes 500 por empresa e items LAZY)")
    void listarCotizacionesResponde200() throws Exception {
        cotizacionGuardada();

        mockMvc.perform(get("/api/cotizaciones").header("Authorization", tokenAdmin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].cliente.nombreComercial").value("Cliente B2B PRUEBA"))
            .andExpect(jsonPath("$.data[0].items[0].nombre").value("Silla PRUEBA lazy"))
            .andExpect(jsonPath("$.data[0].items[0].productoId").value(producto.getId()));
    }

    @Test
    @DisplayName("GET /api/cotizaciones/{id} y estado → 200")
    void detalleYEstadoResponden200() throws Exception {
        Cotizacion c = cotizacionGuardada();

        mockMvc.perform(get("/api/cotizaciones/" + c.getId()).header("Authorization", tokenAdmin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.numeroCotizacion").value(c.getNumeroCotizacion()));

        mockMvc.perform(put("/api/cotizaciones/" + c.getId() + "/estado").param("estado", "ENVIADA")
                .header("Authorization", tokenAdmin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.estadoCotizacion").value("ENVIADA"));
    }

    @Test
    @DisplayName("Enlace público → 200 con solo el nombre de la empresa (sin la entidad Empresa)")
    void publicaSoloNombreEmpresa() throws Exception {
        Cotizacion c = cotizacionGuardada();

        MvcResult r = mockMvc.perform(get("/api/cotizaciones/publica/" + c.getTokenPublico()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.empresa.nombreEmpresa").value("Negocio PRUEBA cotizaciones"))
            .andExpect(jsonPath("$.data.items[0].nombre").value("Silla PRUEBA lazy"))
            .andReturn();
        assertThat(r.getResponse().getContentAsString())
            .doesNotContain(empresa.getCorreoEmpresa())
            .doesNotContain("\"slug\"");
    }

    @Test
    @DisplayName("GET mis-solicitudes de garantía con una solicitud → 200 (antes 500 por usuario LAZY)")
    void misSolicitudesGarantiaResponde200() throws Exception {
        SolicitudGarantia s = new SolicitudGarantia();
        s.setUsuario(cliente);
        s.setProducto(producto);
        s.setDescripcion("No enciende");
        s.setEstado("PENDIENTE");
        s.setEstadoRegistro(1);
        s.setFechaCreacion(LocalDateTime.now());
        s = garantiaRepository.saveAndFlush(s);

        MvcResult r = mockMvc.perform(get("/api/garantias/solicitudes/mis-solicitudes").header("Authorization", tokenCliente))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].productoNombre").value("Silla PRUEBA lazy"))
            .andReturn();
        assertThat(r.getResponse().getContentAsString())
            .doesNotContain(NOTA_INTERNA)
            .doesNotContain("\"roles\"");

        mockMvc.perform(put("/api/garantias/solicitudes/" + s.getId() + "/estado").header("Authorization", tokenAdmin)
                .contentType("application/json").content("{\"estado\":\"EN_REVISION\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.estado").value("EN_REVISION"))
            .andExpect(jsonPath("$.data.productoId").value(producto.getId()));
    }

    @Test
    @DisplayName("GET /api/publicaciones-fb con una publicación → 200 (antes 500 por producto LAZY)")
    void publicacionesFbResponde200() throws Exception {
        PublicacionFacebook p = new PublicacionFacebook();
        p.setProducto(producto);
        p.setTituloFb("Silla PRUEBA");
        publicacionRepository.saveAndFlush(p);

        mockMvc.perform(get("/api/publicaciones-fb").header("Authorization", tokenAdmin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data[0].productoId").value(producto.getId()));
    }

    @Test
    @DisplayName("PUT /api/testimonios/{id}/aprobar → 200 con el mapa de admin (antes 500 por usuario.roles)")
    void aprobarTestimonioResponde200() throws Exception {
        Testimonio t = new Testimonio();
        t.setUsuario(cliente);
        t.setComentario("Muy bueno PRUEBA");
        t.setTipo("TESTIMONIO");
        t = testimonioRepository.saveAndFlush(t);

        MvcResult r = mockMvc.perform(put("/api/testimonios/" + t.getId() + "/aprobar").header("Authorization", tokenAdmin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andReturn();
        assertThat(r.getResponse().getContentAsString())
            .doesNotContain(NOTA_INTERNA)
            .doesNotContain("\"roles\"");
    }
}
