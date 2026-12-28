package com.hotclick.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.seo.SeoSlugs;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@code GET /api/productos/{id}/variantes}: los hermanos del swatch siguen las mismas reglas de
 * visibilidad que el catálogo público (CatalogoPublicoGate) y no se salen del negocio de la ficha.
 */
@DisplayName("Variantes del detalle: solo lo visible del catálogo, del negocio de la ficha")
class VariantesCatalogoVisibilidadTest extends BaseIntegrationTest {

    private static final String PREFIJO = "PRUEBA QA ";

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private CategoriaRepository categoriaRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private ObjectMapper json;

    private Categoria ropa;
    private Empresa norte;
    private Empresa sur;
    private int correlativo;
    private final List<Long> productosCreados = new ArrayList<>();
    private final List<Long> bodegasCreadas = new ArrayList<>();
    private final List<Long> empresasCreadas = new ArrayList<>();
    private Long categoriaCreadaId;

    @BeforeEach
    void setUp() {
        ropa = crearCategoria("ropa");
        norte = crearEmpresa("qa-var-norte", e -> { });
        sur = crearEmpresa("qa-var-sur", e -> { });
    }

    @AfterEach
    void tearDown() {
        productosCreados.forEach(productoRepository::deleteById);
        bodegasCreadas.forEach(bodegaRepository::deleteById);
        if (categoriaCreadaId != null) categoriaRepository.deleteById(categoriaCreadaId);
        empresasCreadas.forEach(empresaRepository::deleteById);
        productosCreados.clear();
        bodegasCreadas.clear();
        empresasCreadas.clear();
        categoriaCreadaId = null;
    }

    @Test
    @DisplayName("El mismo grupo de variantes en otro negocio no se cuela en el selector de colores")
    void variantesDeOtroNegocioNoSeCuelan() throws Exception {
        Producto rojo = crear("rojo", norte, p -> { p.setGrupoVarianteId("g1"); p.setColorVariante("Rojo"); });
        Producto azul = crear("azul", norte, p -> { p.setGrupoVarianteId("g1"); p.setColorVariante("Azul"); });
        Producto otro = crear("otro negocio", sur, p -> { p.setGrupoVarianteId("g1"); p.setColorVariante("Verde"); });

        JsonNode data = pedirVariantes(rojo.getId());

        assertThat(nombres(data)).containsExactly("rojo", "azul");
        assertThat(colores(data)).containsExactly("Rojo", "Azul");
        assertThat(ids(data)).doesNotContain(otro.getId());
    }

    @Test
    @DisplayName("Solo quedan los hermanos que el catálogo público mostraría (oculto, vendido e inactivo fuera)")
    void mismasReglasQueElCatalogoPublico() throws Exception {
        Producto ok = crear("ok", norte, p -> { p.setGrupoVarianteId("g2"); p.setColorVariante("Rojo"); });
        crear("oculto", norte, p -> { p.setGrupoVarianteId("g2"); p.setVisibleCatalogo(false); });
        crear("vendido", norte, p -> { p.setGrupoVarianteId("g2"); p.setVendido(true); });
        crear("inactivo", norte, p -> { p.setGrupoVarianteId("g2"); p.setEstado(Constants.ESTADO_INACTIVO); });

        assertThat(nombres(pedirVariantes(ok.getId()))).containsExactly("ok");
    }

    @Test
    @DisplayName("El stock 0 sigue en los swatches, igual que en el catálogo público")
    void agotadoSigueVisibleComoEnElCatalogoPublico() throws Exception {
        Producto conStock = crear("con stock", norte, p -> p.setGrupoVarianteId("g-stock"));
        crear("agotado", norte, p -> { p.setGrupoVarianteId("g-stock"); p.setStockActual(0); });

        JsonNode data = pedirVariantes(conStock.getId());

        assertThat(nombres(data)).containsExactly("con stock", "agotado");
        assertThat(data.get(1).get("stock").asInt()).isZero();
    }

    @Test
    @DisplayName("Gate de empresa: excluye negocio inactivo, privado, de prueba o sin membresía")
    void gateEmpresaExcluyeNegociosNoPublicos() {
        Empresa inactiva = crearEmpresa("qa-var-inactiva", e -> e.setEstadoEmpresa("PENDIENTE_APROBACION"));
        Empresa privada = crearEmpresa("qa-var-privada", e -> e.setVisibilidadPublica(false));
        Empresa prueba = crearEmpresa("qa-var-prueba", e -> e.setEsPrueba(true));
        Empresa sinMembresia = crearEmpresa("qa-var-sinmembresia",
            e -> e.setEstadoPlan(Constants.ESTADO_PLAN_REQUIERE_MEMBRESIA));
        crear("inactiva", inactiva, p -> p.setGrupoVarianteId("g-empresa"));
        crear("privada", privada, p -> p.setGrupoVarianteId("g-empresa"));
        crear("prueba", prueba, p -> p.setGrupoVarianteId("g-empresa"));
        crear("sin membresia", sinMembresia, p -> p.setGrupoVarianteId("g-empresa"));
        Producto control = crear("control", norte, p -> p.setGrupoVarianteId("g-empresa"));

        assertThat(productoRepository.findVariantesPublicasDelGrupo("g-empresa", inactiva.getId())).isEmpty();
        assertThat(productoRepository.findVariantesPublicasDelGrupo("g-empresa", privada.getId())).isEmpty();
        assertThat(productoRepository.findVariantesPublicasDelGrupo("g-empresa", prueba.getId())).isEmpty();
        assertThat(productoRepository.findVariantesPublicasDelGrupo("g-empresa", sinMembresia.getId())).isEmpty();
        assertThat(productoRepository.findVariantesPublicasDelGrupo("g-empresa", norte.getId()))
            .extracting(Producto::getId).containsExactly(control.getId());
    }

    @Test
    @DisplayName("Productos de plataforma sin empresa conservan sus swatches y no mezclan negocios")
    void productosDePlataformaSinEmpresaConservanSwatches() throws Exception {
        Producto uno = crear("plataforma uno", null, p -> p.setGrupoVarianteId("g-plataforma"));
        Producto dos = crear("plataforma dos", null, p -> p.setGrupoVarianteId("g-plataforma"));
        Producto deNegocio = crear("de negocio", norte, p -> p.setGrupoVarianteId("g-plataforma"));

        JsonNode data = pedirVariantes(uno.getId());

        assertThat(ids(data)).containsExactly(uno.getId(), dos.getId()).doesNotContain(deNegocio.getId());
    }

    @Test
    @DisplayName("Dueño y ADMIN conservan los swatches aunque su negocio aún no sea público")
    void duenoYAdminConservanSwatchesDeNegocioNoPublico() throws Exception {
        Empresa pendiente = crearEmpresa("qa-var-pendiente", e -> e.setEstadoEmpresa("PENDIENTE_APROBACION"));
        Producto base = crear("base", pendiente, p -> p.setGrupoVarianteId("g-dueno"));
        Producto hermano = crear("hermano", pendiente, p -> p.setGrupoVarianteId("g-dueno"));
        Producto ajeno = crear("ajeno", norte, p -> p.setGrupoVarianteId("g-dueno"));

        testUser.setEmpresa(pendiente);
        usuarioRepository.saveAndFlush(testUser);
        String tokenDueno = "Bearer " + jwtUtil.generateToken(testUser.getCorreo(), testUser.getId(),
            Constants.ROL_EMPRENDEDOR, pendiente.getId(), pendiente.getSlug());
        try {
            JsonNode comoDueno = pedirVariantes(base.getId(), tokenDueno);
            JsonNode comoAdmin = pedirVariantes(base.getId(), adminToken);

            assertThat(ids(comoDueno)).containsExactly(base.getId(), hermano.getId()).doesNotContain(ajeno.getId());
            assertThat(ids(comoAdmin)).containsExactly(base.getId(), hermano.getId()).doesNotContain(ajeno.getId());
        } finally {
            testUser.setEmpresa(null);
            usuarioRepository.saveAndFlush(testUser);
        }
    }

    @Test
    @DisplayName("Producto sin grupo de variantes responde lista vacía, como antes")
    void sinGrupoDevuelveListaVacia() throws Exception {
        Producto suelto = crear("suelto", norte, p -> { });

        JsonNode data = pedirVariantes(suelto.getId());

        assertThat(data).isEmpty();
    }

    // ── Lectura ───────────────────────────────────────────────────────────────

    private JsonNode pedirVariantes(Long id) throws Exception {
        return pedirVariantes(id, null);
    }

    private JsonNode pedirVariantes(Long id, String token) throws Exception {
        var request = get("/api/productos/" + id + "/variantes");
        if (token != null) request.header("Authorization", token);
        String cuerpo = mockMvc.perform(request)
            .andExpect(status().isOk()).andReturn().getResponse()
            .getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(cuerpo).get("data");
    }

    private static List<String> nombres(JsonNode data) {
        List<String> salida = new ArrayList<>();
        data.forEach(p -> salida.add(p.get("nombreProducto").asText().substring(PREFIJO.length())));
        return salida;
    }

    private static List<String> colores(JsonNode data) {
        List<String> salida = new ArrayList<>();
        data.forEach(p -> salida.add(p.get("colorVariante").asText()));
        return salida;
    }

    private static List<Long> ids(JsonNode data) {
        List<Long> salida = new ArrayList<>();
        data.forEach(p -> salida.add(p.get("id").asLong()));
        return salida;
    }

    // ── Datos ─────────────────────────────────────────────────────────────────

    private Categoria crearCategoria(String nombre) {
        Categoria c = new Categoria();
        c.setNombreCategoria(PREFIJO + nombre);
        c.setSlug(SeoSlugs.desde(PREFIJO + nombre));
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        Categoria guardada = categoriaRepository.saveAndFlush(c);
        categoriaCreadaId = guardada.getId();
        return guardada;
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
        Empresa guardada = empresaRepository.saveAndFlush(e);
        empresasCreadas.add(guardada.getId());
        return guardada;
    }

    private Producto crear(String nombre, Empresa empresa, Consumer<Producto> ajuste) {
        Bodega b = new Bodega();
        b.setNombreBodega(PREFIJO + "bodega");
        b.setDireccionExacta("Calle de prueba");
        b.setTelefono("00000000");
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        Bodega bodegaGuardada = bodegaRepository.saveAndFlush(b);
        bodegasCreadas.add(bodegaGuardada.getId());
        Producto p = new Producto();
        p.setNombreProducto(PREFIJO + nombre);
        p.setSku("QA-VAR-" + correlativo++);
        p.setPrecioVenta(10000);
        p.setPrecioCompra(6000);
        p.setStockActual(5);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setVisibleCatalogo(true);
        p.setCategoria(ropa);
        p.setEmpresa(empresa);
        p.setBodega(bodegaGuardada);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        ajuste.accept(p);
        Producto guardado = productoRepository.saveAndFlush(p);
        productosCreados.add(guardado.getId());
        return guardado;
    }
}
