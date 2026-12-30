package com.hotclick.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Marca;
import com.hotclick.model.Producto;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MarcaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.seo.SeoSlugs;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** {@code GET /api/productos} con filtros, orden y páginas resueltos en el servidor, sin sesión. */
@DisplayName("Catálogo público paginado en el servidor")
class CatalogoPaginadoTest extends BaseIntegrationTest {

    private static final String PREFIJO = "PRUEBA QA ";

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private MarcaRepository marcaRepository;
    @Autowired private CacheManager cacheManager;
    @Autowired private ObjectMapper json;

    private Categoria ropa;
    private Categoria hogar;
    private Empresa norte;
    private Empresa sur;
    private int correlativo;

    @BeforeEach
    void setUp() {
        limpiarCache();
        ropa = crearCategoria("ropa");
        hogar = crearCategoria("hogar");
        norte = crearEmpresa("qa-pag-norte", e -> { });
        sur = crearEmpresa("qa-pag-sur", e -> { });
    }

    @AfterEach
    void tearDown() {
        productoRepository.deleteAll();
        marcaRepository.deleteAll();
        categoriaRepository.deleteAll();
        bodegaRepository.deleteAll();
        empresaRepository.deleteAll();
        limpiarCache();
    }

    @ParameterizedTest(name = "sort={0}")
    @ValueSource(strings = {"default", "disponibles", "featured", "price_asc", "price_desc", "name"})
    @DisplayName("Recorrer las páginas trae cada producto una sola vez, aunque empaten en precio, nombre y stock")
    void paginasSinRepetirNiSaltar(String sort) throws Exception {
        for (int i = 0; i < 7; i++) crear("igual", norte, p -> { });
        List<Long> esperados = idsDescendentes();

        List<Long> recorridos = new ArrayList<>();
        for (int pagina = 0; pagina < 3; pagina++) {
            JsonNode data = pedir("max=999999&size=3&page=" + pagina + "&sort=" + sort);
            assertThat(data.get("totalElements").asInt()).isEqualTo(7);
            assertThat(data.get("totalPages").asInt()).isEqualTo(3);
            recorridos.addAll(ids(data));
        }
        assertThat(recorridos).containsExactlyElementsOf(esperados);
    }

    @Test
    @DisplayName("Con filtros se ve exactamente lo mismo que en el catálogo sin filtros")
    void mismaVisibilidadQueElCatalogoBase() throws Exception {
        crear("visible", norte, p -> { });
        crear("agotado", norte, p -> p.setStockActual(0));
        crear("oculto", norte, p -> p.setVisibleCatalogo(false));
        crear("vendido", norte, p -> p.setVendido(true));
        crear("inactivo", norte, p -> p.setEstado(Constants.ESTADO_INACTIVO));
        crear("huerfano", norte, p -> p.setEmpresa(null));
        crear("plan nulo", crearEmpresa("qa-pag-plan-nulo", e -> e.setEstadoPlan(null)), p -> { });
        crear("tienda pausada", crearEmpresa("qa-pag-pausada", e -> e.setTiendaPausada(true)), p -> { });
        crear("pendiente", crearEmpresa("qa-pag-pend", e -> e.setEstadoEmpresa("PENDIENTE_APROBACION")), p -> { });
        crear("invisible", crearEmpresa("qa-pag-invis", e -> e.setVisibilidadPublica(false)), p -> { });
        crear("de prueba", crearEmpresa("qa-pag-prueba", e -> e.setEsPrueba(true)), p -> { });
        crear("sin membresia", crearEmpresa("qa-pag-sinplan",
            e -> e.setEstadoPlan(Constants.ESTADO_PLAN_REQUIERE_MEMBRESIA)), p -> { });

        List<String> base = nombres(pedir("size=50"));
        assertThat(base).containsExactly("tienda pausada", "plan nulo", "agotado", "visible");
        assertThat(nombres(pedir("size=50&max=999999"))).isEqualTo(base);
        assertThat(nombres(pedir("size=50&agrupar=true"))).isEqualTo(base);
        assertThat(pedir("tienda=qa-pag-prueba").get("totalElements").asInt()).isZero();
        assertThat(pedir("tienda=qa-pag-sinplan").get("totalElements").asInt()).isZero();
    }

    @Test
    @DisplayName("Categoría, marca, tienda y precio máximo se combinan, y el total cuenta solo lo filtrado")
    void filtrosCombinados() throws Exception {
        Marca marca = crearMarca();
        crear("buscado", norte, p -> { p.setMarca(marca); p.setPrecioVenta(5000); });
        crear("caro", norte, p -> { p.setMarca(marca); p.setPrecioVenta(5001); });
        crear("sin marca", norte, p -> p.setPrecioVenta(5000));
        crear("otra tienda", sur, p -> { p.setMarca(marca); p.setPrecioVenta(5000); });
        crear("otra categoria", norte, p -> { p.setMarca(marca); p.setPrecioVenta(5000); p.setCategoria(hogar); });

        JsonNode data = pedir("categoria=" + SeoSlugs.desde(ropa.getNombreCategoria())
            + "&marcaId=" + marca.getId() + "&tienda=qa-pag-norte&max=5000");

        assertThat(nombres(data)).containsExactly("buscado");
        assertThat(data.get("totalElements").asInt()).isEqualTo(1);
        assertThat(data.get("content").get(0).get("empresaSlug").asText()).isEqualTo("qa-pag-norte");
    }

    @Test
    @DisplayName("Cada orden se aplica a todo el catálogo, no solo a la página")
    void ordenes() throws Exception {
        crear("Banano", norte, p -> { p.setPrecioVenta(300); p.setDestacado(true); });
        crear("almohada", norte, p -> p.setPrecioVenta(100));
        crear("Cobija", norte, p -> { p.setPrecioVenta(200); p.setStockActual(0); });

        assertThat(recorrer("sort=price_asc")).containsExactly("almohada", "Cobija", "Banano");
        assertThat(recorrer("sort=price_desc")).containsExactly("Banano", "Cobija", "almohada");
        assertThat(recorrer("sort=name")).containsExactly("almohada", "Banano", "Cobija");
        assertThat(recorrer("sort=featured")).containsExactly("Banano", "Cobija", "almohada");
        assertThat(recorrer("sort=disponibles")).containsExactly("almohada", "Banano", "Cobija");
        assertThat(recorrer("sort=no-existe")).containsExactly("Cobija", "almohada", "Banano");
    }

    @Test
    @DisplayName("agrupar=true deja una fila por grupo de variantes y negocio; sin pedirlo no agrupa")
    void variantesAgrupadas() throws Exception {
        crear("rojo", norte, p -> { p.setGrupoVarianteId("g1"); p.setPrecioVenta(1000); });
        crear("azul", norte, p -> { p.setGrupoVarianteId("g1"); p.setPrecioVenta(9000); });
        crear("mismo grupo, otro negocio", sur, p -> { p.setGrupoVarianteId("g1"); p.setPrecioVenta(1000); });
        crear("suelto", norte, p -> p.setPrecioVenta(1000));
        crear("grupo vacio 1", norte, p -> { p.setGrupoVarianteId(""); p.setPrecioVenta(1000); });
        crear("grupo vacio 2", norte, p -> { p.setGrupoVarianteId(""); p.setPrecioVenta(1000); });

        JsonNode agrupado = pedir("agrupar=true&size=50");
        assertThat(nombres(agrupado)).containsExactly(
            "grupo vacio 2", "grupo vacio 1", "suelto", "mismo grupo, otro negocio", "azul");
        assertThat(agrupado.get("totalElements").asInt()).isEqualTo(5);
        // Con tope de precio representa al grupo la variante que sí cumple.
        assertThat(nombres(pedir("agrupar=true&size=50&max=1000"))).contains("rojo").doesNotContain("azul");
        assertThat(nombres(pedir("size=50"))).hasSize(6);
    }

    @Test
    @DisplayName("Tamaño sobre el tope de 50 se recorta; fuera de lo que admite PaginacionLimiteFilter da 400 (contrato previo)")
    void limitesDePagina() throws Exception {
        crear("uno", norte, p -> { });

        assertThat(pedir("sort=name&size=60").get("size").asInt()).isEqualTo(50);
        assertThat(pedir("size=10000").get("size").asInt()).isEqualTo(50);
        assertThat(nombres(pedir("sort=name&page=10000"))).isEmpty();
        // El filtro global de /api/** rechaza esto antes de llegar al controlador, igual que antes de la paginacion.
        for (String malo : List.of("size=100000", "size=0", "page=-3", "page=" + Integer.MAX_VALUE)) {
            mockMvc.perform(get("/api/productos?sort=name&" + malo)).andExpect(status().isBadRequest());
        }
    }

    @Test
    @DisplayName("Entradas inválidas: 400 o 404 limpio, nunca 500")
    void entradasInvalidas() throws Exception {
        crear("uno", norte, p -> { });

        mockMvc.perform(get("/api/productos").param("marcaId", "abc")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/productos").param("max", "1e9")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/productos").param("categoria", "no-existe").param("sort", "name"))
            .andExpect(status().isNotFound());
        for (String tienda : List.of("qa\u0000pag", "' OR 1=1 --", "%", "a".repeat(121), "a".repeat(3000))) {
            JsonNode data = leer(mockMvc.perform(get("/api/productos").param("tienda", tienda))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
            assertThat(data.get("totalElements").asInt()).as(tienda).isZero();
        }
        assertThat(nombres(pedir("max=-5"))).containsExactly("uno");
    }

    // ── Lectura ───────────────────────────────────────────────────────────────

    private JsonNode pedir(String consulta) throws Exception {
        return leer(mockMvc.perform(get("/api/productos?" + consulta))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode leer(String cuerpo) throws Exception {
        return json.readTree(cuerpo).get("data");
    }

    /** Nombres recorriendo el catálogo de a una fila: el orden tiene que valer entre páginas. */
    private List<String> recorrer(String consulta) throws Exception {
        List<String> todos = new ArrayList<>();
        for (int pagina = 0; pagina < 3; pagina++) todos.addAll(nombres(pedir(consulta + "&size=1&page=" + pagina)));
        return todos;
    }

    private static List<String> nombres(JsonNode data) {
        List<String> salida = new ArrayList<>();
        data.get("content").forEach(p -> salida.add(p.get("nombreProducto").asText().substring(PREFIJO.length())));
        return salida;
    }

    private static List<Long> ids(JsonNode data) {
        List<Long> salida = new ArrayList<>();
        data.get("content").forEach(p -> salida.add(p.get("id").asLong()));
        return salida;
    }

    private List<Long> idsDescendentes() {
        return productoRepository.findAll().stream().map(Producto::getId)
            .sorted(java.util.Comparator.reverseOrder()).toList();
    }

    // ── Datos ─────────────────────────────────────────────────────────────────

    private void limpiarCache() {
        var cache = cacheManager.getCache("productos-publicos");
        if (cache != null) cache.clear();
    }

    private Categoria crearCategoria(String nombre) {
        Categoria c = new Categoria();
        c.setNombreCategoria(PREFIJO + nombre);
        c.setSlug(SeoSlugs.desde(PREFIJO + nombre));
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        return categoriaRepository.saveAndFlush(c);
    }

    private Marca crearMarca() {
        Marca m = new Marca();
        m.setNombreMarca(PREFIJO + "marca");
        m.setEstado(Constants.ESTADO_ACTIVO);
        m.setAdminCliente(adminUser);
        return marcaRepository.saveAndFlush(m);
    }

    private Empresa crearEmpresa(String slug, Consumer<Empresa> ajuste) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(PREFIJO + slug);
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setVisibilidadPublica(true);
        e.setFechaRegistro(LocalDateTime.now());
        ajuste.accept(e);
        return empresaRepository.saveAndFlush(e);
    }

    private void crear(String nombre, Empresa empresa, Consumer<Producto> ajuste) {
        Bodega b = new Bodega();
        b.setNombreBodega(PREFIJO + "bodega");
        b.setDireccionExacta("Calle de prueba");
        b.setTelefono("00000000");
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        Producto p = new Producto();
        p.setNombreProducto(PREFIJO + nombre);
        p.setSku("QA-PAG-" + correlativo++);
        p.setPrecioVenta(10000);
        p.setPrecioCompra(6000);
        p.setStockActual(5);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(true);
        p.setCategoria(ropa);
        p.setEmpresa(empresa);
        p.setBodega(bodegaRepository.saveAndFlush(b));
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        ajuste.accept(p);
        productoRepository.saveAndFlush(p);
    }
}
