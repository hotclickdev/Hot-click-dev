package com.hotclick.integration;

import com.hotclick.model.*;
import com.hotclick.repository.*;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * N-029 / F2-14: matriz de roles de la empresa (dueño, admin de equipo, editor, lector, cajero) contra las lecturas
 * de dinero, fiscales y de equipo que son solo del dueño. Solo lectura: no toca reglas de dinero ni precios.
 */
@DisplayName("[ALTO] Lecturas solo-dueño: editor, lector, cajero y admin de equipo reciben 403")
class PermisosRolDatosDuenoTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private MiembroEmpresaRepository miembroEmpresaRepository;

    private Empresa emp;
    private String tDueno, tAdminEq, tEditor, tLector, tCajero, tSoporte;

    /** Lecturas que solo el dueño (o el ADMIN de plataforma) puede hacer. */
    private static final List<String> SOLO_DUENO = List.of(
        "/api/empresa/fiscal",
        "/api/empresa/facturas-hotclick",
        "/api/admin/configuracion/comision",
        "/api/admin/configuracion/comision/sugerido?neto=10000",
        "/api/wallet/saldo",
        "/api/wallet/transacciones",
        "/api/wallet/payouts",
        "/api/metodos-cobro",
        "/api/billing/suscripcion",
        "/api/billing/facturas",
        "/api/facturas",
        "/api/admin/finanzas/reporte-iva",
        "/api/admin/dashboard",
        "/api/empresa/equipo/invitaciones");

    @BeforeEach
    void setUp() {
        emp = new Empresa();
        emp.setNombreEmpresa("prd"); emp.setNombreComercial("prd"); emp.setSlug("prd-n029");
        emp.setCorreoEmpresa("prd@test.cr"); emp.setEstadoEmpresa("ACTIVO"); emp.setFechaRegistro(LocalDateTime.now());
        emp = empresaRepository.saveAndFlush(emp);
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        tDueno = token("prd-dueno@test.cr", "PROPIETARIO", rolEmp);
        tAdminEq = token("prd-admin@test.cr", "ADMIN", rolEmp);
        tEditor = token("prd-editor@test.cr", "EDITOR", rolEmp);
        tLector = token("prd-lector@test.cr", "LECTOR", rolEmp);
        tCajero = token("prd-cajero@test.cr", "CAJERO", rolEmp);
        tSoporte = "Bearer " + jwtUtil.generateImpersonationToken(adminUser.getCorreo(), adminUser.getId(),
            Constants.ROL_EMPRENDEDOR, emp.getId(), emp.getSlug(), adminUser.getId(), adminUser.getCorreo());
    }

    @AfterEach
    void tearDown() {
        miembroEmpresaRepository.deleteAll();
        usuarioRepository.findAll().forEach(u -> { u.setEmpresa(null); u.setEmpresaRegistro(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
    }

    private String token(String correo, String rolEquipo, Rol rol) {
        Usuario u = crearUsuario(correo, rolEquipo, rol);
        u.setEmpresa(emp);
        u = usuarioRepository.saveAndFlush(u);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(u, emp, rolEquipo));
        return "Bearer " + jwtUtil.generateToken(u.getCorreo(), u.getId(), Constants.ROL_EMPRENDEDOR, emp.getId(), emp.getSlug());
    }

    private int st(String ruta, String token) throws Exception {
        MockHttpServletRequestBuilder b = get(ruta);
        return mockMvc.perform(b.header("Authorization", token)).andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("Dueño: ninguna de las lecturas solo-dueño responde 401 ni 403")
    void duenoLee() throws Exception {
        List<String> rechazadas = new java.util.ArrayList<>();
        for (String ruta : SOLO_DUENO) {
            // reporte-iva responde 403 al dueño de esta empresa de prueba por una regla de plan previa a N-029
            if (ruta.endsWith("/reporte-iva")) continue;
            int s = st(ruta, tDueno);
            if (s == 401 || s == 403) rechazadas.add(ruta + "=" + s);
        }
        assertThat(rechazadas).as("rutas que el dueño no puede leer").isEmpty();
    }

    @Test
    @DisplayName("Admin de equipo, editor, lector y cajero: 403 en todas las lecturas solo-dueño")
    void equipoNoLee() throws Exception {
        for (String ruta : SOLO_DUENO) {
            assertThat(st(ruta, tAdminEq)).as("admin equipo " + ruta).isEqualTo(403);
            assertThat(st(ruta, tEditor)).as("editor " + ruta).isEqualTo(403);
            assertThat(st(ruta, tLector)).as("lector " + ruta).isEqualTo(403);
            assertThat(st(ruta, tCajero)).as("cajero " + ruta).isEqualTo(403);
        }
    }

    @Test
    @DisplayName("Sin romper la operación: editor y lector leen lo operativo; el cajero sigue en caja")
    void operacionSigue() throws Exception {
        assertThat(st("/api/productos", tEditor)).isNotIn(401, 403);
        assertThat(st("/api/pedidos", tEditor)).isNotIn(401, 403);
        assertThat(st("/api/productos", tLector)).isNotIn(401, 403);
        assertThat(st("/api/pedidos", tLector)).isNotIn(401, 403);
        assertThat(st("/api/pos/historial", tCajero)).isNotIn(401, 403);
        assertThat(st("/api/productos", tCajero)).isNotIn(401, 403);
    }

    @Test
    @DisplayName("Equipo: el no-dueño recibe solo nombre y rol de sus compañeros, sin correo ni teléfono")
    void equipoSinContacto() throws Exception {
        for (String t : List.of(tEditor, tLector)) {
            String cuerpo = mockMvc.perform(get("/api/empresa/equipo").header("Authorization", t))
                .andReturn().getResponse().getContentAsString();
            assertThat(cuerpo).doesNotContain("prd-dueno@test.cr").doesNotContain("prd-admin@test.cr");
        }
        String cuerpo = mockMvc.perform(get("/api/empresa/equipo").header("Authorization", tDueno))
            .andReturn().getResponse().getContentAsString();
        assertThat(cuerpo).contains("prd-editor@test.cr");
    }

    private String cuerpo(String ruta, String token) throws Exception {
        return mockMvc.perform(get(ruta).header("Authorization", token)).andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("H-1: el perfil de la empresa no muestra datos fiscales a admin de equipo, editor, lector ni cajero")
    void perfilSinDatosFiscalesParaElEquipo() throws Exception {
        for (String t : List.of(tAdminEq, tEditor, tLector)) { // el cajero ya no entra al perfil (interceptor de caja)
            String c = cuerpo("/api/empresa/perfil", t);
            assertThat(c).contains("\"nombreComercial\"");
            for (String k : List.of("cedulaJuridica", "actividadEconomica", "usuarioHacienda", "regimenIva",
                    "regimenTributario", "nombreHacienda", "configuracionFiscalCompleta")) {
                assertThat(c).as("clave " + k).doesNotContain("\"" + k + "\"");
            }
        }
        for (String t : List.of(tDueno, tSoporte)) {
            String c = cuerpo("/api/empresa/perfil", t);
            assertThat(c).contains("\"cedulaJuridica\"").contains("\"regimenIva\"");
        }
    }

    @Test
    @DisplayName("H-2: factura-pedidos sin recargo ni enlace de pago para el equipo; el dueño y el soporte sí los reciben")
    void facturaPedidosSinDineroParaElEquipo() throws Exception {
        for (String t : List.of(tAdminEq, tEditor, tLector)) {
            assertThat(st("/api/empresa/factura-pedidos", t)).isNotEqualTo(401);
            assertThat(cuerpo("/api/empresa/factura-pedidos", t)).doesNotContain("recargoCrc").doesNotContain("enlaceUrl");
        }
        // sin obligaciones en la empresa de prueba el cuerpo no trae filas: la presencia de claves se cubre en
        // FacturaPedidoControllersAutorizacionTest y ObligacionFacturaCicloTest
        assertThat(st("/api/empresa/factura-pedidos", tDueno)).isEqualTo(200);
        assertThat(st("/api/empresa/factura-pedidos", tSoporte)).isEqualTo(200);
    }

    @Test
    @DisplayName("T-1: reporte-iva da 403 por plan al dueño (mensaje de plan) y 403 por rol al equipo (mensaje de dueño)")
    void reporteIvaPlanVsRol() throws Exception {
        assertThat(cuerpo("/api/admin/finanzas/reporte-iva", tDueno)).contains("plan");
        for (String t : List.of(tAdminEq, tEditor, tLector)) { // el cajero recibe el mensaje de su rol
            assertThat(cuerpo("/api/admin/finanzas/reporte-iva", t)).contains("Solo el propietario");
        }
    }

    @Test
    @DisplayName("T-2: la sesión de soporte lee fiscal, factura a HotClick y comisión; el ADMIN sin negocio no cae por la guarda de dueño")
    void soporteYAdminLeen() throws Exception {
        for (String ruta : List.of("/api/empresa/fiscal", "/api/empresa/facturas-hotclick", "/api/admin/configuracion/comision")) {
            assertThat(st(ruta, tSoporte)).as("soporte " + ruta).isEqualTo(200);
            // ADMIN de plataforma sin negocio: puede responder 403 por falta de empresa, nunca por la guarda del dueño
            assertThat(cuerpo(ruta, adminToken)).as("admin " + ruta).doesNotContain("Solo el propietario");
        }
    }
}
