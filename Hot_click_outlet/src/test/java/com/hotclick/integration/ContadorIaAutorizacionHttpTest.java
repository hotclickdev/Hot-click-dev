package com.hotclick.integration;

import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Plan;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.PlanRepository;
import com.hotclick.service.contador.ContadorAjustesService;
import com.hotclick.service.contador.ContadorAvisosService;
import com.hotclick.service.contador.ContadorChatService;
import com.hotclick.service.contador.ContadorFiscalService;
import com.hotclick.service.contador.ContadorHaciendaService;
import com.hotclick.service.contador.ContadorNormativaService;
import com.hotclick.service.contador.ContadorParametrosService;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * QA Contador IA (PR #677): matriz de autorización HTTP real (filtro de seguridad + {@code @PreAuthorize} +
 * {@code ContadorAcceso}) sobre los 16 endpoints de /api/admin/contador. Los servicios de negocio están simulados: lo que
 * se prueba es quién llega al controlador. Actores: anónimo, comprador, dueño, cajero, staff con global.companies, ADMIN
 * e impersonación (token real de soporte y uno con claim ADMIN para ejercitar la segunda barrera).
 */
@DisplayName("QA Contador IA: matriz de autorización HTTP de los 16 endpoints")
class ContadorIaAutorizacionHttpTest extends BaseIntegrationTest {

    private static final String B = "/api/admin/contador";

    @MockitoBean private ContadorFiscalService fiscal;
    @MockitoBean private ContadorChatService chat;
    @MockitoBean private ContadorAjustesService ajustes;
    @MockitoBean private ContadorParametrosService parametros;
    @MockitoBean private ContadorNormativaService normativa;
    @MockitoBean private ContadorHaciendaService hacienda;
    @MockitoBean private ContadorAvisosService avisos;

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private PlanRepository planRepository;

    private final List<Long> planes = new ArrayList<>();
    private String tDueno, tCajero, tStaff, tImpSoporte, tImpEscritura, tImpConClaimAdmin;

    @BeforeEach
    void setUp() {
        when(ajustes.ajustes()).thenReturn(ContadorAjustesService.DEFAULTS);
        when(ajustes.actualizar(any())).thenAnswer(i -> i.getArgument(0));
        when(parametros.todos()).thenReturn(Map.of());
        Empresa emp = empresa("cont-a");
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        tDueno = token(miembro("cont-dueno@test.cr", "PROPIETARIO", rolEmp, emp), emp);
        tCajero = token(miembro("cont-cajero@test.cr", "CAJERO", rolEmp, emp), emp);
        tStaff = tokenPara(staffConPermiso(), Constants.ROL_SUPPORT);
        String soporte = jwtUtil.generateImpersonationToken(adminUser.getCorreo(), adminUser.getId(),
            Constants.ROL_EMPRENDEDOR, emp.getId(), emp.getSlug(), adminUser.getId(), adminUser.getCorreo());
        tImpSoporte = "Bearer " + soporte;
        tImpEscritura = "Bearer " + jwtUtil.generateImpersonationWriteToken(soporte, "QA contador IA 15+ caracteres");
        // Defensa en profundidad: aunque un token de impersonación llevara el claim ADMIN, ContadorAcceso lo rechaza.
        tImpConClaimAdmin = "Bearer " + jwtUtil.generateImpersonationToken(adminUser.getCorreo(), adminUser.getId(),
            Constants.ROL_ADMIN, emp.getId(), emp.getSlug(), adminUser.getId(), adminUser.getCorreo());
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM hot_click_rol_permiso_tb");
        jdbcTemplate.update("DELETE FROM hot_click_permiso_tb");
        miembroEmpresaRepository.deleteAll();
        usuarioRepository.findAll().forEach(u -> { u.setEmpresa(null); u.setEmpresaRegistro(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
        planRepository.deleteAllById(planes);
    }

    /** Los 16 endpoints con un cuerpo válido: un ADMIN real recibe 200 en todos. */
    private static Map<String, Supplier<MockHttpServletRequestBuilder>> rutas() {
        Map<String, Supplier<MockHttpServletRequestBuilder>> r = new LinkedHashMap<>();
        r.put("GET este-mes", () -> get(B + "/este-mes"));
        r.put("GET calendario", () -> get(B + "/calendario"));
        r.put("GET borrador/iva", () -> get(B + "/borrador/iva"));
        r.put("GET borrador/rts", () -> get(B + "/borrador/rts"));
        r.put("GET calculadora", () -> get(B + "/calculadora").param("precio", "11300").param("vendedor", "RTS"));
        r.put("POST preguntar", () -> json(post(B + "/preguntar"), "{\"pregunta\":\"¿Cuánto IVA pago este mes?\"}"));
        r.put("GET ajustes", () -> get(B + "/ajustes"));
        r.put("PUT ajustes", () -> json(put(B + "/ajustes"),
            "{\"salarioBaseCrc\":462200,\"topeIaMesUsd\":20.00,\"limitePreguntasDia\":30}"));
        r.put("PUT parametros", () -> json(put(B + "/parametros"), "{\"parametros\":{\"TIPO_PERSONA\":\"FISICA\"}}"));
        r.put("GET normativa", () -> get(B + "/normativa"));
        r.put("POST normativa", () -> json(post(B + "/normativa"),
            "{\"titulo\":\"Ley 9635\",\"fuente\":\"Sitio oficial\",\"texto\":\"Texto de prueba suficientemente largo.\"}"));
        r.put("GET hacienda", () -> get(B + "/hacienda"));
        r.put("GET hacienda/{clave}/borrador", () -> get(B + "/hacienda/FEC_NO_INSCRITOS/borrador"));
        r.put("PUT hacienda/{clave}", () -> json(put(B + "/hacienda/FEC_NO_INSCRITOS"), "{\"confirmada\":true}"));
        r.put("GET avisos", () -> get(B + "/avisos"));
        r.put("POST avisos/{id}/leido", () -> post(B + "/avisos/1/leido"));
        return r;
    }

    @Test
    @DisplayName("Son exactamente 16 endpoints")
    void dieciseis() {
        assertThat(rutas()).hasSize(16);
    }

    @Test
    @DisplayName("Anónimo: 401/403 en los 16")
    void anonimo() throws Exception {
        for (var e : rutas().entrySet()) assertThat(st(e.getValue().get(), null)).as(e.getKey()).isIn(401, 403);
        verifyNoInteractions(fiscal, chat, parametros, normativa, hacienda, avisos);
    }

    @Test
    @DisplayName("Comprador, dueño, cajero y staff global.companies: 403 en los 16 y ningún servicio se toca")
    void noAdmin() throws Exception {
        Map<String, String> actores = new LinkedHashMap<>();
        actores.put("comprador", userToken);
        actores.put("dueño", tDueno);
        actores.put("cajero", tCajero);
        actores.put("staff global.companies", tStaff);
        for (var a : actores.entrySet()) {
            for (var e : rutas().entrySet()) {
                assertThat(st(e.getValue().get(), a.getValue())).as(a.getKey() + " -> " + e.getKey()).isEqualTo(403);
            }
        }
        verifyNoInteractions(fiscal, chat, parametros, normativa, hacienda, avisos);
    }

    @Test
    @DisplayName("ADMIN impersonando (lectura, escritura y con claim ADMIN): 403 en los 16 y ningún servicio se toca")
    void impersonando() throws Exception {
        clearInvocations(ajustes);
        Map<String, String> actores = new LinkedHashMap<>();
        actores.put("soporte lectura", tImpSoporte);
        actores.put("soporte escritura", tImpEscritura);
        actores.put("impersonación con claim ADMIN", tImpConClaimAdmin);
        for (var a : actores.entrySet()) {
            for (var e : rutas().entrySet()) {
                assertThat(st(e.getValue().get(), a.getValue())).as(a.getKey() + " -> " + e.getKey()).isEqualTo(403);
            }
        }
        verifyNoInteractions(fiscal, chat, ajustes, parametros, normativa, hacienda, avisos);
    }

    @Test
    @DisplayName("ADMIN real: 200 en los 16")
    void adminReal() throws Exception {
        for (var e : rutas().entrySet()) assertThat(st(e.getValue().get(), adminToken)).as(e.getKey()).isEqualTo(200);
    }

    @Test
    @DisplayName("ADMIN real, entradas inválidas por HTTP: 400 (nunca 500)")
    void adminEntradasInvalidas() throws Exception {
        assertThat(st(get(B + "/calculadora").param("precio", "0").param("vendedor", "RTS"), adminToken)).isEqualTo(400);
        assertThat(st(get(B + "/calculadora").param("precio", "-1").param("vendedor", "RTS"), adminToken)).isEqualTo(400);
        assertThat(st(get(B + "/calculadora").param("precio", "1000000001").param("vendedor", "RTS"), adminToken)).isEqualTo(400);
        assertThat(st(get(B + "/calculadora").param("precio", "99999999999999999999").param("vendedor", "RTS"), adminToken))
            .as("precio que no cabe en long").isEqualTo(400);
        assertThat(st(get(B + "/calculadora").param("precio", "11300").param("vendedor", "OTRO"), adminToken)).isEqualTo(400);
        assertThat(st(get(B + "/calculadora").param("precio", "11300").param("vendedor", "INSCRITO").param("margenPct", "-1"),
            adminToken)).isEqualTo(400);
        assertThat(st(get(B + "/borrador/iva").param("anio", "2026").param("mes", "13"), adminToken)).isEqualTo(400);
        assertThat(st(json(put(B + "/ajustes"), "{\"salarioBaseCrc\":-1,\"topeIaMesUsd\":20,\"limitePreguntasDia\":30}"),
            adminToken)).isEqualTo(400);
        assertThat(st(json(put(B + "/ajustes"), "{\"salarioBaseCrc\":462200,\"topeIaMesUsd\":-5,\"limitePreguntasDia\":30}"),
            adminToken)).isEqualTo(400);
        assertThat(st(json(put(B + "/ajustes"), "{\"salarioBaseCrc\":462200,\"topeIaMesUsd\":99999,\"limitePreguntasDia\":30}"),
            adminToken)).isEqualTo(400);
        assertThat(st(json(put(B + "/ajustes"), "{\"salarioBaseCrc\":462200,\"topeIaMesUsd\":20,\"limitePreguntasDia\":0}"),
            adminToken)).isEqualTo(400);
        assertThat(st(json(post(B + "/preguntar"), "{\"pregunta\":\"" + "x".repeat(601) + "\"}"), adminToken)).isEqualTo(400);
        assertThat(st(json(put(B + "/parametros"), "{\"parametros\":{}}"), adminToken)).isEqualTo(400);
    }

    // ── fixtures ─────────────────────────────────────────────────────────────

    private Empresa empresa(String slug) {
        Plan p = new Plan();
        p.setNombre("CONT_" + slug + "_" + System.nanoTime());
        p.setComisionPorcentaje(new BigDecimal("9"));
        p = planRepository.saveAndFlush(p);
        planes.add(p.getId());
        Empresa e = new Empresa();
        e.setNombreEmpresa(slug); e.setNombreComercial(slug); e.setSlug(slug);
        e.setCorreoEmpresa(slug + "@test.cr"); e.setEstadoEmpresa("ACTIVO"); e.setFechaRegistro(LocalDateTime.now());
        e.setPlan(p);
        return empresaRepository.saveAndFlush(e);
    }

    private Usuario miembro(String correo, String rolEquipo, Rol rol, Empresa emp) {
        Usuario u = crearUsuario(correo, rolEquipo, rol);
        u.setEmpresa(emp);
        u = usuarioRepository.saveAndFlush(u);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(u, emp, rolEquipo));
        return u;
    }

    private String token(Usuario u, Empresa emp) {
        return "Bearer " + jwtUtil.generateToken(u.getCorreo(), u.getId(), Constants.ROL_EMPRENDEDOR, emp.getId(), emp.getSlug());
    }

    private Usuario staffConPermiso() {
        Rol rol = obtenerOCrearRol(Constants.ROL_SUPPORT, 5);
        Usuario s = crearUsuario("cont-staff@hotclick.cr", "Staff", rol);
        jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS hot_click_rol_permiso_tb "
            + "(fk_id_rol BIGINT, fk_id_permiso INT, fk_id_estado INT)");
        jdbcTemplate.update("INSERT INTO hot_click_permiso_tb (nombre_permiso, descripcion, modulo, fk_id_estado) "
            + "VALUES (?, ?, ?, 1)", Constants.PERM_GLOBAL_COMPANIES, "QA", "global");
        Integer idPermiso = jdbcTemplate.queryForObject(
            "SELECT id_permiso FROM hot_click_permiso_tb WHERE nombre_permiso = ?", Integer.class, Constants.PERM_GLOBAL_COMPANIES);
        jdbcTemplate.update("INSERT INTO hot_click_rol_permiso_tb (fk_id_rol, fk_id_permiso, fk_id_estado) VALUES (?, ?, 1)",
            rol.getId(), idPermiso);
        return s;
    }

    private int st(MockHttpServletRequestBuilder b, String token) throws Exception {
        if (token != null) b.header("Authorization", token);
        return mockMvc.perform(b).andReturn().getResponse().getStatus();
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b, String json) {
        return b.contentType(MediaType.APPLICATION_JSON).content(json);
    }
}
