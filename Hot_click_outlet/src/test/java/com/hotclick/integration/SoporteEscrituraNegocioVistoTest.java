package com.hotclick.integration;

import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.utils.Constants;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * «Ver como el negocio» con motivo al entrar: el ADMIN hace los cambios del dueño sobre el negocio visto, nunca sobre
 * otro. El plan y las cuentas de cobro solo se leen; cambiar dinero y la cuenta propia del ADMIN siguen negados.
 */
@DisplayName("[SOPORTE] Escritura sobre el negocio visto")
class SoporteEscrituraNegocioVistoTest extends BaseIntegrationTest {

    private static final String MOTIVO = "{\"motivo\":\"Ticket 500: el dueno pidio ayuda con su panel\"}";

    @Autowired private EmpresaRepository empresas;
    @Autowired private BodegaRepository bodegas;
    @Autowired private ProductoRepository productos;
    @Autowired private CategoriaRepository categorias;
    @Autowired private TurnoCajaRepository turnos;
    @Autowired private AuditoriaAdminRepository auditoria;
    @Autowired private TokenRevocadoRepository revocados;
    @Autowired private MetodoCobroRepository cobros;
    @Autowired private CobroSuscripcionRepository cobrosPlan;
    @Autowired private PlanRepository planes;

    private Empresa visto;
    private Empresa otro;
    private MiembroEmpresa editorVisto;
    private MiembroEmpresa editorOtro;
    private Categoria categoria;
    private String soporte;

    @BeforeEach
    void setUp() throws Exception {
        visto = empresa("soporte-visto");
        otro = empresa("soporte-otro");
        miembro("sop-dueno-a@test.cr", "PROPIETARIO", visto);
        miembro("sop-dueno-b@test.cr", "PROPIETARIO", otro);
        editorVisto = miembro("sop-editor-a@test.cr", "EDITOR", visto);
        editorOtro = miembro("sop-editor-b@test.cr", "EDITOR", otro);
        Categoria c = new Categoria();
        c.setNombreCategoria("Cat-Soporte");
        c.setEstado(Constants.ESTADO_ACTIVO);
        c.setAdminCliente(adminUser);
        categoria = categorias.saveAndFlush(c);

        MockHttpServletResponse r = llamar(POST, rutaEntrar(), MOTIVO, adminToken);
        assertThat(r.getStatus()).isEqualTo(200);
        assertThat(JsonPath.<String>read(r.getContentAsString(), "$.data.modo")).isEqualTo("ESCRITURA");
        assertThat(JsonPath.<Number>read(r.getContentAsString(), "$.data.expiraEn").longValue())
            .isBetween(System.currentTimeMillis(), System.currentTimeMillis() + 10 * 60_000L);
        soporte = "Bearer " + JsonPath.read(r.getContentAsString(), "$.data.accessToken");
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM hot_click_movimiento_stock_tb");
        cobros.deleteAll();
        cobrosPlan.deleteAll();
        planes.findByNombre("PLAN-SOPORTE").ifPresent(planes::delete);
        turnos.deleteAll();
        productos.deleteAll();
        categorias.deleteAll();
        bodegas.deleteAll();
        miembroEmpresaRepository.deleteAll();
        auditoria.deleteAll();
        revocados.deleteAll();
        usuarioRepository.findAll().forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresas.deleteAll();
    }

    @Test
    @DisplayName("Entrar: motivo corto da 400 sin abrir sesión; sin motivo queda en lectura; quien no es ADMIN, 403")
    void entrar() throws Exception {
        auditoria.deleteAll();
        assertThat(llamar(POST, rutaEntrar(), "{\"motivo\":\"corto\"}", adminToken).getStatus()).isEqualTo(400);
        assertThat(auditoria.count()).isZero();
        assertThat(llamar(POST, rutaEntrar(), MOTIVO, userToken).getStatus()).isEqualTo(403);
        assertThat(llamar(POST, rutaEntrar(), MOTIVO, soporte).getStatus()).as("soporte no abre otra sesión").isEqualTo(403);

        String lectura = llamar(POST, rutaEntrar(), null, adminToken).getContentAsString();
        assertThat(JsonPath.<String>read(lectura, "$.data.modo")).isEqualTo("LECTURA");
        assertThat(llamar(PUT, "/api/empresa/perfil", "{\"nombreComercial\":\"No\"}",
            "Bearer " + JsonPath.read(lectura, "$.data.accessToken")).getStatus()).isEqualTo(403);
    }

    @Test
    @DisplayName("Bodegas y productos: se crean en el negocio visto; los de otro negocio no se editan ni se borran")
    void bodegasYProductos() throws Exception {
        ok(POST, "/api/bodegas", "{\"nombreBodega\":\"B\",\"direccionExacta\":\"Y\",\"telefono\":\"00000002\"}");
        assertThat(bodegas.findAll()).extracting(b -> b.getEmpresa().getId()).containsExactly(visto.getId());

        ok(POST, "/api/productos?empresaId=" + otro.getId(), producto("Nuevo", "SOP-1"));
        Producto creado = productos.findAll().get(0);
        assertThat(creado.getEmpresaId()).isEqualTo(visto.getId());
        ok(PUT, "/api/productos/" + creado.getId(), producto("Editado", "SOP-1"));
        assertThat(productos.findById(creado.getId()).orElseThrow().getNombreProducto()).isEqualTo("Editado");

        Bodega ajena = bodegaDe(otro);
        Producto ajeno = productoDe(otro, ajena);
        negado(PUT, "/api/productos/" + ajeno.getId(), producto("Robado", "SOP-2"));
        negado(DELETE, "/api/productos/" + ajeno.getId(), null);
        negado(DELETE, "/api/bodegas/" + ajena.getId(), null);
        assertThat(productos.findById(ajeno.getId()).orElseThrow().getNombreProducto()).isEqualTo("Ajeno");
        assertThat(bodegas.findById(ajena.getId()).orElseThrow().getEstado()).isEqualTo(Constants.ESTADO_ACTIVO);
    }

    @Test
    @DisplayName("Equipo: ve la lista completa, cambia el rol y quita en el negocio visto; el miembro de otro negocio no cambia")
    void equipo() throws Exception {
        assertThat(ok(GET, "/api/empresa/equipo", null)).contains("sop-editor-a@test.cr").doesNotContain("sop-editor-b@test.cr");
        ok(GET, "/api/empresa/equipo/invitaciones", null);
        ok(PUT, "/api/empresa/equipo/" + editorVisto.getUsuario().getId() + "/rol", "{\"rolEnEmpresa\":\"LECTOR\"}");
        assertThat(rol(editorVisto)).isEqualTo("LECTOR");
        ok(PUT, "/api/empresa/equipo/" + editorVisto.getUsuario().getId() + "/rol", "{\"rolEnEmpresa\":\"CAJERO\"}");
        ok(DELETE, "/api/empresa/equipo/" + editorVisto.getUsuario().getId(), null);

        for (String nuevo : List.of("LECTOR", "CAJERO")) {
            negado(PUT, "/api/empresa/equipo/" + editorOtro.getUsuario().getId() + "/rol", "{\"rolEnEmpresa\":\"" + nuevo + "\"}");
        }
        negado(DELETE, "/api/empresa/equipo/" + editorOtro.getUsuario().getId(), null);
        assertThat(rol(editorOtro)).isEqualTo("EDITOR");
        assertThat(miembroEmpresaRepository.findById(editorOtro.getId()).orElseThrow().getEstado()).isEqualTo(1);

        // D216: soporte invita solo por /equipo/soporte (código 2FA y aviso al dueño).
        assertThat(estado(POST, "/api/empresa/equipo",
            "{\"nombre\":\"Ana\",\"correo\":\"sop-nueva@test.cr\",\"rolEnEmpresa\":\"ADMIN\"}")).isEqualTo(403);
    }

    @Test
    @DisplayName("Caja: el turno que el ADMIN dejó abierto en otro negocio no se usa ni se cierra desde el negocio visto")
    void caja() throws Exception {
        TurnoCaja ajeno = new TurnoCaja();
        ajeno.setUsuario(adminUser);
        ajeno.setEmpresa(otro);
        ajeno = turnos.saveAndFlush(ajeno);

        assertThat(ok(GET, "/api/pos/caja/activo", null)).doesNotContain("\"id\":" + ajeno.getId() + ",");
        ok(POST, "/api/pos/caja/abrir", "{\"montoInicial\":1000}");
        TurnoCaja propio = turnos.findByUsuario_IdAndEmpresa_IdAndEstado(adminUser.getId(), visto.getId(), "ABIERTO").orElseThrow();
        negado(PUT, "/api/pos/caja/" + ajeno.getId() + "/cerrar", "{\"montoDeclarado\":0}");
        ok(PUT, "/api/pos/caja/" + propio.getId() + "/cerrar", "{\"montoDeclarado\":1000}");
        assertThat(turnos.findById(ajeno.getId()).orElseThrow().getEstado()).isEqualTo("ABIERTO");
    }

    @Test
    @DisplayName("Ajustes: el perfil cambia solo en el negocio visto y queda auditado con el ADMIN y ese negocio")
    void ajustes() throws Exception {
        ok(PUT, "/api/empresa/perfil", "{\"nombreComercial\":\"Cambiado\",\"empresaId\":\"" + otro.getId() + "\"}");
        assertThat(empresas.findById(visto.getId()).orElseThrow().getNombreComercial()).isEqualTo("Cambiado");
        assertThat(empresas.findById(otro.getId()).orElseThrow().getNombreComercial()).isEqualTo("soporte-otro");
        assertThat(auditoria.findAll()).anySatisfy(a -> {
            assertThat(a.getAccion()).isEqualTo("IMPERSONACION_ESCRITURA");
            assertThat(a.getAdminId()).isEqualTo(adminUser.getId());
            assertThat(a.getEmpresaId()).isEqualTo(visto.getId());
            assertThat(a.getDetalle()).startsWith("PUT /api/empresa/perfil -> 200").contains("Ticket 500");
        });
    }

    @Test
    @DisplayName("Plan y cobros: soporte lee lo del negocio visto (en lectura y en escritura), con las cuentas enmascaradas")
    void leePlanYCobros() throws Exception {
        cuenta(visto, MetodoCobro.TIPO_SINPE, "00001234");
        cuenta(visto, MetodoCobro.TIPO_IBAN, "CR00000000000000005678");
        cuenta(otro, MetodoCobro.TIPO_SINPE, "00009999");
        Plan plan = new Plan();
        plan.setNombre("PLAN-SOPORTE");
        plan = planes.saveAndFlush(plan);
        CobroSuscripcion pendiente = new CobroSuscripcion();
        pendiente.setEmpresaId(visto.getId());
        pendiente.setPlanId(plan.getId());
        pendiente.setOrderNumber("SOPORTE-1");
        pendiente.setMontoCrc(1000L);
        cobrosPlan.saveAndFlush(pendiente);

        String lectura = "Bearer " + JsonPath.read(
            llamar(POST, rutaEntrar(), null, adminToken).getContentAsString(), "$.data.accessToken");
        for (String token : List.of(soporte, lectura)) {
            String cobros = leer("/api/metodos-cobro?empresaId=" + otro.getId(), token);
            assertThat(JsonPath.<List<String>>read(cobros, "$.data[*].mascara"))
                .containsExactlyInAnyOrder("••••-1234", "CR00 **** 5678");
            assertThat(cobros).doesNotContain("00001234", "CR00000000000000005678", "9999", "destino");
            assertThat(JsonPath.<String>read(leer("/api/billing/suscripcion", token), "$.estado")).isEqualTo("SIN_SUSCRIPCION");
            assertThat(JsonPath.<String>read(leer("/api/billing/plan-pendiente", token), "$.plan")).isEqualTo("PLAN-SOPORTE");
        }
    }

    @ParameterizedTest(name = "{0} {1} sigue en 403")
    @CsvSource({
        "POST,/api/wallet/payout", "GET,/api/wallet/saldo", "GET,/api/wallet/payouts",
        "POST,/api/metodos-cobro", "PUT,/api/metodos-cobro/1", "PUT,/api/metodos-cobro/1/predeterminado",
        "POST,/api/metodos-cobro/onvo/enlace",
        "POST,/api/billing/cancelar", "POST,/api/billing/trial", "POST,/api/billing/trial/tarjeta",
        "POST,/api/billing/checkout/1", "POST,/api/billing/cambiar-plan/1", "POST,/api/billing/completar-pago",
        "POST,/api/billing/reconciliar-pago", "PUT,/api/billing/preferencias",
        "PUT,/api/empresa/perfil/fiscal", "PUT,/api/empresa/perfil/pin-cert"})
    @DisplayName("Dinero, plan y datos fiscales: negados también con escritura")
    void dineroSigueNegado(String metodo, String ruta) throws Exception {
        assertThat(estado(HttpMethod.valueOf(metodo), ruta, "{\"monto\":1000,\"pin\":\"1234\",\"tipo\":\"SINPE\",\"dato\":\"00000000\"}")).isEqualTo(403);
    }

    @ParameterizedTest(name = "{0} {1} no toca la cuenta del ADMIN")
    @CsvSource({
        "POST,/api/auth/cambiar-negocio", "POST,/api/auth/change-password", "POST,/api/auth/nuevo-negocio",
        "POST,/api/auth/cerrar-todas-sesiones",
        "POST,/api/auth/2fa/disable", "POST,/api/auth/webauthn/register/start", "POST,/api/cuenta/cierre",
        "PUT,/api/usuarios/1", "POST,/api/telegram/vincular", "DELETE,/api/telegram/vincular",
        "POST,/api/equipo-invitaciones/aceptar"})
    @DisplayName("Cuenta propia: 403 con código propio y auditada")
    void cuentaPropia(String metodo, String ruta) throws Exception {
        MockHttpServletResponse r = llamar(HttpMethod.valueOf(metodo), ruta, "{}", soporte);
        assertThat(r.getStatus()).isEqualTo(403);
        assertThat(JsonPath.<String>read(r.getContentAsString(), "$.code")).isEqualTo("IMPERSONACION_CUENTA_PROPIA");
        assertThat(auditoria.findAll()).anyMatch(a -> "IMPERSONACION_ESCRITURA_RECHAZADA".equals(a.getAccion())
            && a.getDetalle().startsWith(metodo + " " + ruta));
    }

    @Test
    @DisplayName("Cuenta propia: variantes de la ruta (barra final, punto, %xx, ;params, //) no esquivan el 403")
    void cuentaPropiaVariantesDeRuta() throws Exception {
        for (String ruta : List.of("/api/cuenta/cierre/", "/api/cuenta/./cierre", "/api/cuenta/%63ierre",
                "/api/cuenta/cierre;jsessionid=x", "//api/cuenta/cierre",
                "/api/auth/cerrar-todas-sesiones/", "/api/auth/%63errar-todas-sesiones")) {
            var req = request(POST, java.net.URI.create("http://localhost" + ruta)).header("Authorization", soporte);
            req.contentType(MediaType.APPLICATION_JSON).content("{}");
            int estado = mockMvc.perform(req).andReturn().getResponse().getStatus();
            assertThat(estado).as("POST " + ruta).isIn(400, 403);
        }
    }

    private String rutaEntrar() {
        return "/api/admin/empresas/" + visto.getId() + "/impersonar";
    }

    private MockHttpServletResponse llamar(HttpMethod metodo, String ruta, String json, String token) throws Exception {
        var req = request(metodo, ruta).header("Authorization", token);
        if (json != null) req.contentType(MediaType.APPLICATION_JSON).content(json);
        return mockMvc.perform(req).andReturn().getResponse();
    }

    private int estado(HttpMethod metodo, String ruta, String json) throws Exception {
        return llamar(metodo, ruta, json, soporte).getStatus();
    }

    private String ok(HttpMethod metodo, String ruta, String json) throws Exception {
        MockHttpServletResponse r = llamar(metodo, ruta, json, soporte);
        assertThat(r.getStatus()).as(metodo + " " + ruta + " " + r.getContentAsString()).isBetween(200, 299);
        return r.getContentAsString();
    }

    private String leer(String ruta, String token) throws Exception {
        MockHttpServletResponse r = llamar(GET, ruta, null, token);
        assertThat(r.getStatus()).as("GET " + ruta).isEqualTo(200);
        return r.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    private void cuenta(Empresa e, String tipo, String destino) {
        MetodoCobro m = new MetodoCobro();
        m.setEmpresa(e);
        m.setTipo(tipo);
        m.setDestino(destino);
        m.setMascara("-");
        cobros.saveAndFlush(m);
    }

    private void negado(HttpMethod metodo, String ruta, String json) throws Exception {
        assertThat(estado(metodo, ruta, json)).as(metodo + " " + ruta).isBetween(400, 499);
    }

    private String producto(String nombre, String sku) {
        return String.format("{\"nombreProducto\":\"%s\",\"sku\":\"%s\",\"precioVenta\":12000,\"precioCompra\":8000,"
            + "\"stockActual\":20,\"stockMinimo\":1,\"categoriaId\":%d}", nombre, sku, categoria.getId());
    }

    private String rol(MiembroEmpresa m) {
        return miembroEmpresaRepository.findById(m.getId()).orElseThrow().getRolEnEmpresa();
    }

    private Empresa empresa(String slug) {
        Empresa e = new Empresa();
        e.setNombreEmpresa(slug);
        e.setNombreComercial(slug);
        e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr");
        e.setEstadoEmpresa("ACTIVO");
        e.setFechaRegistro(LocalDateTime.now());
        return empresas.saveAndFlush(e);
    }

    private MiembroEmpresa miembro(String correo, String rolEquipo, Empresa e) {
        Usuario u = crearUsuario(correo, "Persona", obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5));
        u.setEmpresa(e);
        return miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(usuarioRepository.saveAndFlush(u), e, rolEquipo));
    }

    private Bodega bodegaDe(Empresa e) {
        Bodega b = new Bodega();
        b.setNombreBodega("Ajena");
        b.setDireccionExacta("Calle 1");
        b.setTelefono("00000003");
        b.setAdminCliente(adminUser);
        b.setEmpresa(e);
        b.setEstado(Constants.ESTADO_ACTIVO);
        return bodegas.saveAndFlush(b);
    }

    private Producto productoDe(Empresa e, Bodega b) {
        Producto p = new Producto();
        p.setNombreProducto("Ajeno");
        p.setSku("SOP-2");
        p.setPrecioVenta(10000);
        p.setPrecioCompra(7000);
        p.setStockActual(5);
        p.setStockMinimo(1);
        p.setEstado(Constants.ESTADO_ACTIVO);
        p.setCategoria(categoria);
        p.setEmpresa(e);
        p.setBodega(b);
        p.setAdminCliente(adminUser);
        p.setFechaCreacion(LocalDateTime.now());
        return productos.saveAndFlush(p);
    }
}
