package com.hotclick.integration;

import com.hotclick.model.Bodega;
import com.hotclick.model.Categoria;
import com.hotclick.model.Contenido;
import com.hotclick.model.ContenidoSubida;
import com.hotclick.model.Empresa;
import com.hotclick.model.Producto;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.BodegaRepository;
import com.hotclick.repository.CategoriaRepository;
import com.hotclick.repository.ContenidoRepository;
import com.hotclick.repository.ContenidoSubidaRepository;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.ProductoRepository;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * IDOR y autorización del espacio de contenido (interruptor encendido): un vendedor no puede ver, editar, publicar ni
 * borrar el contenido de otro, no puede adjuntar productos ajenos, el negocio nunca sale del cuerpo, y lo público no
 * expone borradores ni tiendas no visibles.
 */
@DisplayName("[CRÍTICO] Contenido de tiendas: IDOR, autorización y lo público")
@TestPropertySource(properties = "hotclick.contenido.enabled=true")
class ContenidoIdorTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private ContenidoRepository contenidoRepository;
    @Autowired private ContenidoSubidaRepository subidaRepository;
    @Autowired private ProductoRepository productoRepository;
    @Autowired private BodegaRepository bodegaRepository;
    @Autowired private CategoriaRepository categoriaRepository;

    private Empresa empresaA;
    private Empresa empresaB;
    private String tokenA;
    private String tokenB;
    private String tokenSinEmpresa;
    private Producto productoA;
    private Bodega bodegaA;
    private Categoria categoria;
    private Contenido borradorA;
    private Contenido publicadoA;

    private static final String BASE = "/api/vendedor/contenido";
    private static final String CUERPO = "{\"tipo\":\"DETRAS\",\"titulo\":\"Así hacemos el pan\",\"intro\":\"Desde las 4\","
        + "\"pasos\":[\"Amasar\"],\"videoUrl\":\"https://youtu.be/abc123\"}";

    @BeforeEach
    void setUp() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        empresaA = crearEmpresa("Contenido Alpha", "cont-alpha", "cont-a@test.cr");
        empresaB = crearEmpresa("Contenido Beta", "cont-beta", "cont-b@test.cr");
        Usuario duenoA = conEmpresa(crearUsuario("cont-dueno-a@test.cr", "Dueno A", rolEmp), empresaA);
        Usuario duenoB = conEmpresa(crearUsuario("cont-dueno-b@test.cr", "Dueno B", rolEmp), empresaB);
        Usuario sinEmpresa = crearUsuario("cont-sin-empresa@test.cr", "Sin Empresa", rolEmp);
        tokenA = tokenPara(duenoA, Constants.ROL_EMPRENDEDOR);
        tokenB = tokenPara(duenoB, Constants.ROL_EMPRENDEDOR);
        tokenSinEmpresa = tokenPara(sinEmpresa, Constants.ROL_EMPRENDEDOR);

        categoria = categoriaRepository.findAll().stream().findFirst().orElseGet(() -> {
            Categoria c = new Categoria();
            c.setNombreCategoria("Cat-Contenido");
            c.setEstado(Constants.ESTADO_ACTIVO);
            c.setAdminCliente(adminUser);
            return categoriaRepository.saveAndFlush(c);
        });
        bodegaA = crearBodega(empresaA);
        productoA = crearProducto(empresaA);

        borradorA = contenido(empresaA, Contenido.BORRADOR, "Borrador de A");
        publicadoA = contenido(empresaA, Contenido.PUBLICADO, "Publicado de A");
    }

    @AfterEach
    void tearDown() {
        contenidoRepository.deleteAll();
        subidaRepository.deleteAll();
        productoRepository.deleteAll();
        bodegaRepository.deleteAll();
        categoriaRepository.deleteAll();
        usuarioRepository.findAll().stream().filter(u -> u.getEmpresa() != null)
            .forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    // ── Vendedor ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("comprador, vendedor sin empresa y anónimo no pueden usar el espacio del vendedor")
    void sinPermiso() throws Exception {
        mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE).header("Authorization", userToken)).andExpect(status().isForbidden());
        mockMvc.perform(get(BASE).header("Authorization", tokenSinEmpresa)).andExpect(status().isForbidden());
        mockMvc.perform(post(BASE).header("Authorization", tokenSinEmpresa).contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("el vendedor B no ve el contenido de A: ni en el listado ni por id (404)")
    void bNoVeAjeno() throws Exception {
        mockMvc.perform(get(BASE).header("Authorization", tokenB))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[*].id", not(hasItem(borradorA.getId().intValue()))));
        mockMvc.perform(get(BASE + "/" + borradorA.getId()).header("Authorization", tokenB)).andExpect(status().isNotFound());
        mockMvc.perform(get(BASE + "/" + borradorA.getId()).header("Authorization", tokenA))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.titulo").value("Borrador de A"));
    }

    @Test
    @DisplayName("B no puede editar, publicar ni borrar el contenido de A (404) y nada cambia")
    void bNoToca() throws Exception {
        mockMvc.perform(put(BASE + "/" + borradorA.getId()).header("Authorization", tokenB)
            .contentType(MediaType.APPLICATION_JSON).content(CUERPO)).andExpect(status().isNotFound());
        mockMvc.perform(post(BASE + "/" + borradorA.getId() + "/publicar").header("Authorization", tokenB)).andExpect(status().isNotFound());
        mockMvc.perform(delete(BASE + "/" + borradorA.getId()).header("Authorization", tokenB)).andExpect(status().isNotFound());
        Contenido sigue = contenidoRepository.findById(borradorA.getId()).orElseThrow();
        assertThat(sigue.getTitulo()).isEqualTo("Borrador de A");
        assertThat(sigue.getEstado()).isEqualTo(Contenido.BORRADOR);
    }

    @Test
    @DisplayName("el negocio sale del token: un empresaId, estado o vistas en el cuerpo se ignoran")
    void massAssignment() throws Exception {
        String cuerpo = "{\"tipo\":\"CONSEJO\",\"titulo\":\"Mío\",\"empresaId\":" + empresaA.getId()
            + ",\"estado\":\"PUBLICADO\",\"vistas\":999,\"motivo\":\"x\",\"videoUrl\":\"https://youtu.be/abc\"}";
        mockMvc.perform(post(BASE).header("Authorization", tokenB).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.empresaId").value(empresaB.getId().intValue()))
            .andExpect(jsonPath("$.data.estado").value("BORRADOR"))
            .andExpect(jsonPath("$.data.vistas").value(0));
    }

    @Test
    @DisplayName("B no puede relacionar un producto de A; A sí puede con el suyo")
    void productosAjenos() throws Exception {
        String conProducto = "{\"tipo\":\"USO\",\"titulo\":\"Cómo usarlo\",\"productoIds\":[" + productoA.getId() + "]}";
        mockMvc.perform(post(BASE).header("Authorization", tokenB).contentType(MediaType.APPLICATION_JSON).content(conProducto))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Solo podés relacionar productos de tu negocio"));
        mockMvc.perform(post(BASE).header("Authorization", tokenA).contentType(MediaType.APPLICATION_JSON).content(conProducto))
            .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("B no puede adjuntar una foto que no subió su negocio por el espacio de contenido")
    void fotoAjena() throws Exception {
        String cuerpo = "{\"tipo\":\"USO\",\"titulo\":\"Con foto\",\"imagenes\":[\"https://otro-sitio.test/foto.jpg\"]}";
        mockMvc.perform(post(BASE).header("Authorization", tokenB).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("B no puede adjuntar el video archivo de A (la clave lleva el negocio)")
    void videoAjeno() throws Exception {
        String clave = "contenido/videos/" + empresaA.getId() + "/6f9619ff-8b86-d011-b42d-00c04fc964ff.mp4";
        String cuerpo = "{\"tipo\":\"USO\",\"titulo\":\"Con video\",\"videoClave\":\"" + clave + "\"}";
        mockMvc.perform(post(BASE).header("Authorization", tokenB).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
            .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("validación del cuerpo: título vacío o largo, más de 3 productos y más de 8 pasos → 400")
    void validacionDelCuerpo() throws Exception {
        for (String cuerpo : new String[] {
            "{\"tipo\":\"USO\",\"titulo\":\"\"}",
            "{\"tipo\":\"USO\",\"titulo\":\"" + "x".repeat(81) + "\"}",
            "{\"tipo\":\"USO\",\"titulo\":\"ok\",\"productoIds\":[1,2,3,4]}",
            "{\"tipo\":\"USO\",\"titulo\":\"ok\",\"pasos\":[\"1\",\"2\",\"3\",\"4\",\"5\",\"6\",\"7\",\"8\",\"9\"]}",
            "{\"tipo\":\"USO\",\"titulo\":\"ok\",\"pasos\":[\"" + "p".repeat(141) + "\"]}"
        }) {
            mockMvc.perform(post(BASE).header("Authorization", tokenA).contentType(MediaType.APPLICATION_JSON).content(cuerpo))
                .andExpect(status().isBadRequest());
        }
    }

    @Test
    @DisplayName("A publica un contenido con video por enlace → PUBLICADO; editarlo lo vuelve borrador")
    void publicarYEditar() throws Exception {
        mockMvc.perform(put(BASE + "/" + borradorA.getId()).header("Authorization", tokenA)
            .contentType(MediaType.APPLICATION_JSON).content(CUERPO)).andExpect(status().isOk());
        mockMvc.perform(post(BASE + "/" + borradorA.getId() + "/publicar").header("Authorization", tokenA))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.estado").value("PUBLICADO"));
        mockMvc.perform(put(BASE + "/" + borradorA.getId()).header("Authorization", tokenA)
            .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.estado").value("BORRADOR"));
    }

    // ── Admin ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("la cola de revisión es solo del ADMIN: vendedor y comprador → 403")
    void colaSoloAdmin() throws Exception {
        mockMvc.perform(get("/api/admin/contenido").header("Authorization", tokenA)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/contenido").header("Authorization", userToken)).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/admin/contenido/" + borradorA.getId() + "/aprobar").header("Authorization", tokenA))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/contenido").header("Authorization", adminToken)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("B1: aprobar exige actualizadoEn; si el contenido cambió responde 409 CONTENIDO_CAMBIO; con la fecha correcta publica")
    void aprobarConFechaDeRevision() throws Exception {
        Contenido enRevision = contenido(empresaA, Contenido.EN_REVISION, "En revisión de A");
        String url = "/api/admin/contenido/" + enRevision.getId() + "/aprobar";
        mockMvc.perform(put(url).header("Authorization", adminToken)).andExpect(status().isBadRequest());
        mockMvc.perform(put(url).header("Authorization", adminToken).contentType(MediaType.APPLICATION_JSON)
            .content("{\"actualizadoEn\":\"2020-01-01T00:00:00\"}"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.data.codigo").value("CONTENIDO_CAMBIO"));
        Contenido visto = contenidoRepository.findById(enRevision.getId()).orElseThrow();
        mockMvc.perform(put(url).header("Authorization", adminToken).contentType(MediaType.APPLICATION_JSON)
            .content("{\"actualizadoEn\":\"" + visto.getActualizadoEn() + "\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.estado").value("PUBLICADO"));
    }

    @Test
    @DisplayName("A1/B2: un video solo se adjunta si está registrado para el negocio y no está RECHAZADO; el estado sale de la tabla")
    void videoSegunTablaDeSubidas() throws Exception {
        String sinFila = "contenido/videos/" + empresaA.getId() + "/6f9619ff-8b86-d011-b42d-00c04fc964ff.mp4";
        String revision = "contenido/videos/" + empresaA.getId() + "/7f9619ff-8b86-d011-b42d-00c04fc964ff.mp4";
        String rechazado = "contenido/videos/" + empresaA.getId() + "/8f9619ff-8b86-d011-b42d-00c04fc964ff.mp4";
        subidaRepository.save(new ContenidoSubida(empresaA.getId(), revision, ContenidoSubida.VIDEO, ContenidoSubida.EN_REVISION, null));
        subidaRepository.save(new ContenidoSubida(empresaA.getId(), rechazado, ContenidoSubida.VIDEO, ContenidoSubida.RECHAZADA, null));
        for (String clave : new String[] {sinFila, rechazado}) {
            mockMvc.perform(post(BASE).header("Authorization", tokenA).contentType(MediaType.APPLICATION_JSON)
                .content("{\"tipo\":\"USO\",\"titulo\":\"Con video\",\"videoClave\":\"" + clave + "\"}"))
                .andExpect(status().isBadRequest());
        }
        mockMvc.perform(post(BASE).header("Authorization", tokenA).contentType(MediaType.APPLICATION_JSON)
            .content("{\"tipo\":\"USO\",\"titulo\":\"Con video\",\"videoClave\":\"" + revision + "\"}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.data.videoEnRevision").value(true));
    }

    // ── Público ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("lo público solo muestra PUBLICADO: el borrador, en revisión y rechazado no aparecen ni por id")
    void publicoSoloPublicado() throws Exception {
        Contenido enRevision = contenido(empresaA, Contenido.EN_REVISION, "En revisión de A");
        Contenido rechazado = contenido(empresaA, Contenido.RECHAZADO, "Rechazado de A");
        mockMvc.perform(get("/api/public/contenido"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[*].id", hasItem(publicadoA.getId().intValue())))
            .andExpect(jsonPath("$.data.items[*].id", not(hasItem(borradorA.getId().intValue()))))
            .andExpect(jsonPath("$.data.items[*].id", not(hasItem(enRevision.getId().intValue()))))
            .andExpect(jsonPath("$.data.items[*].id", not(hasItem(rechazado.getId().intValue()))));
        for (Contenido c : new Contenido[] {borradorA, enRevision, rechazado}) {
            mockMvc.perform(get("/api/public/contenido/" + c.getId())).andExpect(status().isNotFound());
        }
        mockMvc.perform(get("/api/public/contenido/" + publicadoA.getId()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.titulo").value("Publicado de A"))
            .andExpect(jsonPath("$.data.tienda.slug").value("cont-alpha"))
            .andExpect(jsonPath("$.data.estado").doesNotExist())
            .andExpect(jsonPath("$.data.motivo").doesNotExist())
            .andExpect(jsonPath("$.data.empresaId").doesNotExist());
    }

    @Test
    @DisplayName("una tienda no visible (oculta, pausada o de prueba) no expone su contenido publicado")
    void tiendaNoVisible() throws Exception {
        empresaA.setVisibilidadPublica(false);
        empresaRepository.saveAndFlush(empresaA);
        mockMvc.perform(get("/api/public/contenido"))
            .andExpect(jsonPath("$.data.items[*].id", not(hasItem(publicadoA.getId().intValue()))));
        mockMvc.perform(get("/api/public/contenido/" + publicadoA.getId())).andExpect(status().isNotFound());

        empresaA.setVisibilidadPublica(true);
        empresaA.setTiendaPausada(true);
        empresaRepository.saveAndFlush(empresaA);
        mockMvc.perform(get("/api/public/contenido/" + publicadoA.getId())).andExpect(status().isNotFound());

        empresaA.setTiendaPausada(false);
        empresaA.setEsPrueba(true);
        empresaRepository.saveAndFlush(empresaA);
        mockMvc.perform(get("/api/public/contenido/" + publicadoA.getId())).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("/api/tienda/{slug}/contenido: solo lo publicado de esa tienda, no el de otra")
    void porTienda() throws Exception {
        Contenido deB = contenido(empresaB, Contenido.PUBLICADO, "Publicado de B");
        mockMvc.perform(get("/api/tienda/cont-alpha/contenido"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[*].id", hasItem(publicadoA.getId().intValue())))
            .andExpect(jsonPath("$.data.items[*].id", not(hasItem(borradorA.getId().intValue()))))
            .andExpect(jsonPath("$.data.items[*].id", not(hasItem(deB.getId().intValue()))));
        mockMvc.perform(get("/api/tienda/no-existe-esta-tienda/contenido")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("el detalle suma una vista, una sola por IP y hora")
    void vistas() throws Exception {
        mockMvc.perform(get("/api/public/contenido/" + publicadoA.getId())).andExpect(status().isOk());
        mockMvc.perform(get("/api/public/contenido/" + publicadoA.getId())).andExpect(status().isOk());
        assertThat(contenidoRepository.findById(publicadoA.getId()).orElseThrow().getVistas()).isEqualTo(1);
    }

    @Test
    @DisplayName("el filtro por tipo funciona y un tipo inventado no devuelve nada")
    void filtroPorTipo() throws Exception {
        mockMvc.perform(get("/api/public/contenido?tipo=DETRAS"))
            .andExpect(jsonPath("$.data.items[*].id", hasItem(publicadoA.getId().intValue())));
        mockMvc.perform(get("/api/public/contenido?tipo=HISTORIA"))
            .andExpect(jsonPath("$.data.items[*].id", not(hasItem(publicadoA.getId().intValue()))));
        mockMvc.perform(get("/api/public/contenido?tipo=XXX")).andExpect(jsonPath("$.data.total").value(0));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private Contenido contenido(Empresa empresa, String estado, String titulo) {
        Contenido c = new Contenido();
        c.setEmpresaId(empresa.getId());
        c.setTipo(Contenido.TIPO_DETRAS);
        c.setTitulo(titulo);
        c.setEstado(estado);
        c.setVideoUrl("https://youtu.be/abc");
        if (Contenido.PUBLICADO.equals(estado)) c.setPublicadoEn(LocalDateTime.now());
        return contenidoRepository.saveAndFlush(c);
    }

    private Empresa crearEmpresa(String nombre, String slug, String correo) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(nombre);
        e.setSlug(slug);
        e.setCorreoEmpresa(correo);
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        return empresaRepository.saveAndFlush(e);
    }

    private Usuario conEmpresa(Usuario u, Empresa empresa) {
        u.setEmpresa(empresa);
        return usuarioRepository.saveAndFlush(u);
    }

    private Bodega crearBodega(Empresa empresa) {
        Bodega b = new Bodega();
        b.setNombreBodega("Bodega Contenido");
        b.setDireccionExacta("Calle Test 1");
        b.setTelefono("00000006");
        b.setHorarioApertura(LocalTime.of(8, 0));
        b.setHorarioCierre(LocalTime.of(18, 0));
        b.setAdminCliente(adminUser);
        b.setEmpresa(empresa);
        b.setEstado(Constants.ESTADO_ACTIVO);
        return bodegaRepository.saveAndFlush(b);
    }

    private Producto crearProducto(Empresa empresa) {
        Producto p = new Producto();
        p.setNombreProducto("Producto Contenido A");
        p.setSku("SKU-CONT-A");
        p.setPrecioVenta(10000);
        p.setPrecioCompra(7000);
        p.setStockActual(5);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setCategoria(categoria);
        p.setEmpresa(empresa);
        p.setBodega(bodegaA);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productoRepository.saveAndFlush(p);
    }
}
