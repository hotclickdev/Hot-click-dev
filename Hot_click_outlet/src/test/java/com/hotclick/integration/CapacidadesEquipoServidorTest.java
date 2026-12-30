package com.hotclick.integration;

import com.hotclick.model.Empresa;
import com.hotclick.model.MiembroEmpresa;
import com.hotclick.model.Plan;
import com.hotclick.model.Rol;
import com.hotclick.model.Usuario;
import com.hotclick.repository.EmpresaRepository;
import com.hotclick.repository.MiembroEmpresaRepository;
import com.hotclick.repository.PlanRepository;
import com.hotclick.security.CapacidadesEquipo;
import com.hotclick.security.CapacidadesEquipo.Capacidad;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Compara la tabla informativa de {@link CapacidadesEquipo} con lo que el servidor responde de verdad:
 * una petición real (que ya existe) por cada capacidad, ejecutada con el token de cada rol de equipo.
 * Regla: si la tabla incluye la capacidad, la respuesta no puede ser 401 ni 403; si no la incluye, 403.
 * Diferencias conocidas y correctas (mismo conjunto de reglas que hoy): el CAJERO lee productos y bodegas
 * porque la caja los necesita, y el LECTOR lee datos de caja. Cualquier otra diferencia hace fallar la prueba.
 */
@DisplayName("CapacidadesEquipo vs servidor: una petición real por capacidad y rol")
class CapacidadesEquipoServidorTest extends BaseIntegrationTest {

    @Autowired private EmpresaRepository empresaRepository;
    @Autowired private MiembroEmpresaRepository miembroEmpresaRepository;
    @Autowired private PlanRepository planRepository;

    private static final List<String> ROLES = List.of(
        CapacidadesEquipo.PROPIETARIO, CapacidadesEquipo.ADMIN, CapacidadesEquipo.EDITOR,
        CapacidadesEquipo.LECTOR, CapacidadesEquipo.CAJERO);

    /** Diferencias servidor-más-abierto-que-la-tabla que ya son correctas: clave "ROL|capacidad". */
    private static final Set<String> DIFERENCIAS_CONOCIDAS = Set.of(
        "CAJERO|" + Capacidad.PRODUCTOS.id(), // el POS del CAJERO consulta el catálogo
        "LECTOR|" + Capacidad.POS.id());      // el LECTOR mira los datos de caja (solo lectura)

    private Empresa emp;
    private Plan planReportes;
    private final Map<String, String> tokens = new LinkedHashMap<>();

    @BeforeEach
    void setUp() {
        // El negocio lleva un plan con las funciones que usan las rutas de prueba (CRM, reportes)
        // para que el 403 no venga del plan sino del rol.
        planReportes = new Plan();
        planReportes.setNombre("CES-REPORTEST");
        planReportes.setTienePos(true);
        planReportes.setTieneCrm(true);
        planReportes.setTieneReportes(true);
        planReportes = planRepository.saveAndFlush(planReportes);

        Empresa e = new Empresa();
        e.setNombreEmpresa("CES"); e.setNombreComercial("CES"); e.setSlug("ces-tabla");
        e.setCorreoEmpresa("ces-tabla@test.cr"); e.setEstadoEmpresa("ACTIVO"); e.setFechaRegistro(LocalDateTime.now());
        e.setPlan(planReportes);
        emp = empresaRepository.saveAndFlush(e);
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        for (String rol : ROLES) {
            tokens.put(rol, miembro("ces-" + rol.toLowerCase(Locale.ROOT) + "@test.cr", rol, rolEmp));
        }
    }

    @AfterEach
    void tearDown() {
        miembroEmpresaRepository.deleteAll();
        usuarioRepository.findAll().forEach(u -> { u.setEmpresa(null); usuarioRepository.save(u); });
        empresaRepository.deleteAll();
        if (planReportes != null) planRepository.delete(planReportes);
    }

    private String miembro(String correo, String rolEquipo, Rol rol) {
        Usuario u = crearUsuario(correo, rolEquipo, rol);
        u.setEmpresa(emp);
        u = usuarioRepository.saveAndFlush(u);
        miembroEmpresaRepository.saveAndFlush(new MiembroEmpresa(u, emp, rolEquipo));
        return "Bearer " + jwtUtil.generateToken(u.getCorreo(), u.getId(), Constants.ROL_EMPRENDEDOR, emp.getId(), emp.getSlug());
    }

    /** Builder fresco por llamada: reusarlo acumularía headers Authorization de varios roles. */
    private record Peticion(String ruta, java.util.function.Supplier<MockHttpServletRequestBuilder> builder) {}

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b, String body) {
        return b.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    /**
     * Una petición representativa por capacidad, todas de rutas que ya existen.
     * Excluidas con motivo:
     *  - {@code importar}: solo POST con carga de archivos (no hay lectura representativa); mismo guard
     *    solo-dueño (SoloPropietarioNegocioInterceptor) que panel/borrar-datos, ya cubierto aquí.
     *  - {@code ia}: sus rutas llaman a proveedores externos y cobran (generar-ia, /api/admin/ai); no se
     *    invocan desde pruebas. Mismo guard solo-dueño que panel.
     */
    private Map<String, Peticion> peticiones() {
        Map<String, Peticion> m = new LinkedHashMap<>();
        m.put(Capacidad.POS.id(), new Peticion("GET /api/pos/caja/activo", () -> get("/api/pos/caja/activo")));
        m.put(Capacidad.PEDIDOS.id(), new Peticion("GET /api/pedidos", () -> get("/api/pedidos")));
        m.put(Capacidad.PRODUCTOS.id(), new Peticion("GET /api/productos", () -> get("/api/productos")));
        m.put(Capacidad.STOCK.id(), new Peticion("GET /api/stock/movimientos/999999", () -> get("/api/stock/movimientos/999999")));
        m.put(Capacidad.CLIENTES.id(), new Peticion("GET /api/crm/clientes", () -> get("/api/crm/clientes")));
        m.put(Capacidad.EDITAR.id(), new Peticion("POST /api/categorias", () -> json(post("/api/categorias"), "{}")));
        m.put(Capacidad.VISIBILIDAD.id(),
            new Peticion("PUT /api/empresa/perfil/visibilidad",
                () -> json(put("/api/empresa/perfil/visibilidad"), "{\"visibilidadPublica\":false}")));
        m.put(Capacidad.PANEL.id(), new Peticion("GET /api/admin/dashboard", () -> get("/api/admin/dashboard")));
        m.put(Capacidad.REPORTES_COSTOS.id(),
            new Peticion("GET /api/admin/finanzas/reporte-iva", () -> get("/api/admin/finanzas/reporte-iva")));
        m.put(Capacidad.PLAN.id(), new Peticion("GET /api/billing/suscripcion", () -> get("/api/billing/suscripcion")));
        m.put(Capacidad.DINERO.id(), new Peticion("GET /api/metodos-cobro", () -> get("/api/metodos-cobro")));
        m.put(Capacidad.FISCAL.id(), new Peticion("GET /api/empresa/fiscal", () -> get("/api/empresa/fiscal")));
        m.put(Capacidad.EQUIPO.id(), new Peticion("POST /api/empresa/equipo", () -> json(post("/api/empresa/equipo"), "{}")));
        m.put(Capacidad.SUCURSALES.id(), new Peticion("GET /api/sucursales", () -> get("/api/sucursales")));
        m.put(Capacidad.PUBLICIDAD.id(), new Peticion("GET /api/admin/ads/gastos", () -> get("/api/admin/ads/gastos")));
        m.put(Capacidad.BORRAR_DATOS.id(),
            new Peticion("GET /api/admin/reset-confirmacion", () -> get("/api/admin/reset-confirmacion")));
        return m;
    }

    private int status(MockHttpServletRequestBuilder b, String token) throws Exception {
        return mockMvc.perform(b.header("Authorization", token)).andReturn().getResponse().getStatus();
    }

    @Test
    @DisplayName("por cada capacidad y rol: incluida → no 401/403; no incluida → 403 (diferencias en una sola lista)")
    void tablaCoincideConElServidor() throws Exception {
        List<String> diferencias = new ArrayList<>();
        for (var capacidad : peticiones().entrySet()) {
            for (String rol : ROLES) {
                if (DIFERENCIAS_CONOCIDAS.contains(rol + "|" + capacidad.getKey())) continue;
                boolean enTabla = CapacidadesEquipo.de(rol).contains(capacidad.getKey());
                int st = status(capacidad.getValue().builder().get(), tokens.get(rol));
                if (enTabla && (st == 401 || st == 403)) {
                    diferencias.add(rol + " con '" + capacidad.getKey() + "' [" + capacidad.getValue().ruta()
                        + "] respondió " + st + ", pero la tabla dice que sí tiene la capacidad");
                } else if (!enTabla && st != 403) {
                    diferencias.add(rol + " con '" + capacidad.getKey() + "' [" + capacidad.getValue().ruta()
                        + "] respondió " + st + ", pero la tabla dice que no la tiene");
                }
            }
        }
        System.out.println("CAP-SRV diferencias=" + diferencias);
        assertThat(diferencias).as("diferencias entre CapacidadesEquipo y el servidor").isEmpty();
    }

    @Test
    @DisplayName("diferencias conocidas y correctas: CAJERO lee catálogo/bodegas, LECTOR lee datos de caja")
    void diferenciasConocidasSeMantienen() throws Exception {
        assertThat(status(get("/api/productos"), tokens.get(CapacidadesEquipo.CAJERO))).isNotEqualTo(403);
        assertThat(status(get("/api/bodegas"), tokens.get(CapacidadesEquipo.CAJERO))).isNotEqualTo(403);
        assertThat(status(get("/api/pos/caja/activo"), tokens.get(CapacidadesEquipo.LECTOR))).isNotEqualTo(403);
    }
}
