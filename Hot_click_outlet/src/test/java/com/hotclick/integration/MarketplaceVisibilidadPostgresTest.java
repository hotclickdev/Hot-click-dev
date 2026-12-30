package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.CatalogoMaestro;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CatalogoMaestroRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.function.Consumer;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * La búsqueda y la ficha del marketplace aplican la misma visibilidad que el catálogo público.
 * <p>
 * Corre sobre PostgreSQL real porque las consultas usan {@code tsvector}, {@code plainto_tsquery} e
 * {@code immutable_unaccent}, que H2 no tiene. Opt-in con {@code HC_PG_TEST_URL} (Postgres DESECHABLE, nunca el de
 * QA ni producción); esquema propio, recreado al arrancar.
 */
@EnabledIfEnvironmentVariable(named = "HC_PG_TEST_URL", matches = ".+")
@DisplayName("Marketplace PG: solo se busca y se ofrece lo visible")
class MarketplaceVisibilidadPostgresTest extends BaseIntegrationTest {

    private static final String SCHEMA = "hc_marketplace_visible";

    private static String urlBase;
    private static String usuario;
    private static String clave;

    @DynamicPropertySource
    static void postgres(DynamicPropertyRegistry r) {
        separar(System.getenv("HC_PG_TEST_URL"));
        JdbcTemplate admin = new JdbcTemplate(new DriverManagerDataSource(urlBase, usuario, clave));
        admin.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
        admin.execute("CREATE SCHEMA " + SCHEMA);
        r.add("spring.datasource.url",
            () -> urlBase + (urlBase.contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA);
        r.add("spring.datasource.username", () -> usuario);
        r.add("spring.datasource.password", () -> clave);
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        r.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
        r.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.PostgreSQLDialect");
        r.add("spring.jpa.properties.hibernate.default_schema", () -> SCHEMA);
        r.add("spring.jpa.hibernate.ddl-auto", () -> "create");
        r.add("spring.flyway.enabled", () -> "false");
    }

    private static void separar(String url) {
        int q = url.indexOf('?');
        StringBuilder resto = new StringBuilder();
        if (q >= 0) {
            for (String par : url.substring(q + 1).split("&")) {
                String[] kv = par.split("=", 2);
                String v = kv.length > 1 ? URLDecoder.decode(kv[1], StandardCharsets.UTF_8) : "";
                if ("user".equals(kv[0])) usuario = v;
                else if ("password".equals(kv[0])) clave = v;
                else resto.append(resto.length() == 0 ? "" : "&").append(par);
            }
        }
        urlBase = (q >= 0 ? url.substring(0, q) : url) + (resto.length() > 0 ? "?" + resto : "");
    }

    @Autowired private CatalogoMaestroRepository catalogoRepo;
    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private ProductoRepository productoRepository;

    private Categoria categoria;
    private int secuencia;

    private CatalogoMaestro normal;
    private CatalogoMaestro compartido;
    private Producto delVisibleEnCompartido;
    private CatalogoMaestro soloOculto;

    @BeforeEach
    void armar() {
        // Lo que en producción crean V73 y V74 (aquí el esquema lo arma Hibernate).
        jdbcTemplate.execute("CREATE OR REPLACE FUNCTION " + SCHEMA + ".immutable_unaccent(text) RETURNS text "
            + "AS $$ SELECT $1 $$ LANGUAGE sql IMMUTABLE STRICT");
        jdbcTemplate.execute("ALTER TABLE " + SCHEMA + ".hot_click_catalogo_maestro_tb ADD COLUMN IF NOT EXISTS "
            + "busqueda_ts tsvector GENERATED ALWAYS AS (to_tsvector('spanish', coalesce(nombre, ''))) STORED");

        Categoria c = new Categoria();
        c.setNombreCategoria("Cat marketplace visible");
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        categoria = categoriaRepository.saveAndFlush(c);

        Empresa visible = empresa("visible", e -> { });

        normal = catalogo("Bicicleta normal");
        producto(normal, visible, p -> { });

        soloOculto = catalogo("Bicicleta de tienda oculta");
        producto(soloOculto, empresa("oculta", e -> e.setVisibilidadPublica(false)), p -> { });
        producto(catalogo("Bicicleta de tienda suspendida"),
            empresa("suspendida", e -> e.setEstadoEmpresa("SUSPENDIDO_IMPAGO")), p -> { });
        producto(catalogo("Bicicleta de tienda de prueba"), empresa("prueba", e -> e.setEsPrueba(true)), p -> { });
        producto(catalogo("Bicicleta sin membresia"),
            empresa("sin-membresia", e -> e.setEstadoPlan(Constants.ESTADO_PLAN_REQUIERE_MEMBRESIA)), p -> { });
        producto(catalogo("Bicicleta vendida"), visible, p -> p.setVendido(true));
        producto(catalogo("Bicicleta no visible"), visible, p -> p.setVisibleCatalogo(false));
        producto(catalogo("Bicicleta inactiva"), visible, p -> p.setEstado(0));

        // Un mismo artículo: la tienda oculta es más barata y aun así no puede ganar ni contar.
        compartido = catalogo("Bicicleta compartida");
        delVisibleEnCompartido = producto(compartido, visible, p -> p.setPrecioVenta(20000));
        producto(compartido, empresa("oculta-barata", e -> e.setVisibilidadPublica(false)),
            p -> p.setPrecioVenta(1000));
    }

    @AfterEach
    void limpiar() {
        productoRepository.deleteAll();
        catalogoRepo.deleteAll();
        categoriaRepository.deleteAll();
        bodegaRepository.deleteAll();
        empresaRepository.deleteAll();
    }

    @Test
    @DisplayName("sin término: solo salen el artículo normal y el compartido, y el total coincide")
    void listadoCompleto() throws Exception {
        buscarYComprobar("");
    }

    @Test
    @DisplayName("con término: la búsqueda de texto aplica los mismos filtros")
    void busquedaPorTexto() throws Exception {
        buscarYComprobar("bicicleta");
    }

    @Test
    @DisplayName("el vendedor oculto no gana el Buy Box, no suma vendedores ni fija el precio desde")
    void ofertaDeTiendaOcultaNoCuenta() throws Exception {
        String item = "$.items[?(@.catalogoId == " + compartido.getId() + ")]";
        mockMvc.perform(get("/api/marketplace/buscar").param("size", "100"))
            .andExpect(status().isOk())
            .andExpect(jsonPath(item + ".buyBoxProductoId")
                .value(containsInAnyOrder(delVisibleEnCompartido.getId().intValue())))
            .andExpect(jsonPath(item + ".precioDesde").value(containsInAnyOrder(20000)))
            .andExpect(jsonPath(item + ".totalVendedores").value(containsInAnyOrder(1)));
    }

    @Test
    @DisplayName("ficha del marketplace: no lista vendedores ocultos")
    void fichaSinVendedoresOcultos() throws Exception {
        mockMvc.perform(get("/api/marketplace/productos/" + compartido.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.vendedorPrincipal.productoId").value(delVisibleEnCompartido.getId().intValue()))
            .andExpect(jsonPath("$.alternativas").isEmpty());
        mockMvc.perform(get("/api/marketplace/productos/" + soloOculto.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.vendedorPrincipal").value(nullValue()));
    }

    private void buscarYComprobar(String q) throws Exception {
        mockMvc.perform(get("/api/marketplace/buscar").param("q", q).param("size", "100"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[*].catalogoId")
                .value(containsInAnyOrder(normal.getId().intValue(), compartido.getId().intValue())))
            .andExpect(jsonPath("$.total").value(2));
    }

    private CatalogoMaestro catalogo(String nombre) {
        CatalogoMaestro cm = new CatalogoMaestro();
        cm.setNombre(nombre);
        return catalogoRepo.saveAndFlush(cm);
    }

    private Empresa empresa(String slug, Consumer<Empresa> ajuste) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(slug);
        e.setSlug("mkv-" + slug);
        e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setVisibilidadPublica(true);
        e.setEsPrueba(false);
        e.setFechaRegistro(LocalDateTime.now(Constants.ZONA_CR));
        ajuste.accept(e);
        return empresaRepository.saveAndFlush(e);
    }

    private Producto producto(CatalogoMaestro cm, Empresa empresa, Consumer<Producto> ajuste) {
        String sku = "MKV-" + (++secuencia);
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega " + sku);
        b.setDireccionExacta("Calle Test 1");
        b.setTelefono("00000006");
        b.setHorarioApertura(LocalTime.of(8, 0));
        b.setHorarioCierre(LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        bodegaRepository.saveAndFlush(b);
        Producto p = new Producto();
        p.setNombreProducto(cm.getNombre());
        p.setSku(sku);
        p.setPrecioVenta(10000);
        p.setPrecioCompra(500);
        p.setStockActual(5);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(true);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(b);
        p.setCatalogoMaestro(cm);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now(Constants.ZONA_CR));
        ajuste.accept(p);
        return productoRepository.saveAndFlush(p);
    }
}
