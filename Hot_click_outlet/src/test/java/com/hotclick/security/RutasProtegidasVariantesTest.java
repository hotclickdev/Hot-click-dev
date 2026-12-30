package com.hotclick.security;

import com.hotclick.integration.BaseIntegrationTest;
import com.hotclick.model.Rol;
import com.hotclick.utils.Constants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Condición de las excepciones osv de GHSA-qrf8-rpgm-gx6r (CVE-2026-59414, barra final en matchers de Spring Boot):
 * ninguna variante de ruta (barra final, //, ;params, %2e, %2F, mayúsculas...) puede dar 2xx ni 3xx a una identidad
 * que no debe entrar a una zona de {@code SecurityAuthorizationRules}. Se acepta 4xx (400 firewall, 401, 403, 404, 405).
 * Cadena de seguridad real (MockMvc). La guarda de configuración está en {@link CondicionesExcepcionOsvSpringTest}.
 */
@DisplayName("Variantes de ruta no abren zonas protegidas (condición excepción osv GHSA-qrf8-rpgm-gx6r)")
class RutasProtegidasVariantesTest extends BaseIntegrationTest {

    private enum Quien { ANONIMO, COMPRADOR, EMPRENDEDOR }

    private record Caso(String metodo, String ruta) {}

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    private String tokenEmprendedor;

    @BeforeEach
    void identidades() {
        Rol rolEmp = obtenerOCrearRol(Constants.ROL_EMPRENDEDOR, 5);
        tokenEmprendedor = tokenPara(crearUsuario("variantes-emp@test.cr", "Emp Variantes", rolEmp), Constants.ROL_EMPRENDEDOR);
    }

    // ── Zonas (una por tipo de regla de SecurityAuthorizationRules) ───────────

    /** Zona ADMIN: ni anónimo, ni comprador, ni EMPRENDEDOR. */
    private static final List<Caso> SOLO_ADMIN = List.of(
        new Caso("GET", "/api/admin/auditorias/x"), new Caso("GET", "/api/usuarios"),
        new Caso("GET", "/api/security/x"), new Caso("GET", "/api/inventario/x"),
        new Caso("GET", "/api/admin/billing/x"), new Caso("POST", "/api/admin/seed-demo"),
        new Caso("GET", "/api/admin/observabilidad/x"), new Caso("GET", "/api/servicios"),
        new Caso("DELETE", "/api/servicios/1"), new Caso("GET", "/api/testimonios/admin"),
        new Caso("GET", "/api/admin/encargos-foto"), new Caso("PUT", "/api/recolecciones/1/tarifa"),
        new Caso("GET", "/api/telegram/admin/x"), new Caso("GET", "/api/admin/soporte/x"),
        new Caso("GET", "/api/admin/imagenes/x"), new Caso("GET", "/api/admin/contador/x"),
        new Caso("GET", "/api/admin/configuracion/fiscal"), new Caso("GET", "/api/admin/empresas/1"),
        new Caso("GET", "/api/admin/payouts/x"), new Caso("GET", "/api/admin/pagos"),
        new Caso("GET", "/api/admin/contenido"), new Caso("GET", "/api/admin/cualquier-cosa"),
        new Caso("GET", "/actuator/health"));

    /** Zona vendedor: ADMIN o EMPRENDEDOR; no anónimo ni comprador. */
    private static final List<Caso> VENDEDOR = List.of(
        new Caso("GET", "/api/productos/admin/todos"), new Caso("GET", "/api/productos/fondo-blanco/x"),
        new Caso("POST", "/api/productos"), new Caso("PUT", "/api/productos/1"),
        new Caso("DELETE", "/api/productos/1"), new Caso("PATCH", "/api/productos/1/visibilidad-catalogo"),
        new Caso("PUT", "/api/productos/1/imagenes/2"), new Caso("GET", "/api/ventas"),
        new Caso("GET", "/api/crm/x"), new Caso("GET", "/api/stock/x"), new Caso("GET", "/api/extraccion/x"),
        new Caso("GET", "/api/pedidos"), new Caso("PUT", "/api/pedidos/1/estado"),
        new Caso("DELETE", "/api/pedidos/1"), new Caso("GET", "/api/encargos"),
        new Caso("GET", "/api/encargos/kpis"), new Caso("GET", "/api/recolecciones"),
        new Caso("GET", "/api/metodos-cobro"), new Caso("GET", "/api/telegram/x"),
        new Caso("GET", "/api/garantias/solicitudes"), new Caso("GET", "/api/empresa/perfil"),
        new Caso("PUT", "/api/empresa/perfil"), new Caso("GET", "/api/empresa/equipo"),
        new Caso("GET", "/api/sucursales"), new Caso("GET", "/api/admin/dashboard"),
        new Caso("GET", "/api/admin/finanzas/x"), new Caso("POST", "/api/admin/importar/x"),
        new Caso("GET", "/api/vendedor/contenido"), new Caso("GET", "/api/empresa/fiscal"),
        // solo EMPRENDEDOR dentro de la empresa; igualmente cerradas al comprador y al anónimo
        new Caso("GET", "/api/empresa/equipo/invitaciones"), new Caso("POST", "/api/empresa/equipo"),
        new Caso("PUT", "/api/empresa/equipo/1/rol"));

    /** Zona comprador autenticado: cualquier sesión; el anónimo no entra. */
    private static final List<Caso> AUTENTICADO = List.of(
        new Caso("GET", "/api/billing/x"), new Caso("GET", "/api/garantias/solicitudes/mis-solicitudes"),
        new Caso("GET", "/api/auth/mis-negocios"), new Caso("POST", "/api/auth/cerrar-todas-sesiones"),
        new Caso("POST", "/api/auth/2fa/email/enable"), new Caso("POST", "/api/equipo-invitaciones/aceptar"),
        new Caso("GET", "/api/tenant/x"), new Caso("GET", "/api/pedidos/usuario/1"),
        new Caso("GET", "/api/productos/pos/x"), new Caso("POST", "/api/reportes-producto"),
        new Caso("GET", "/api/ruta-api-inexistente"), new Caso("GET", "/ruta-spa-desconocida-xyz"));

    /** denyAll: nadie (probado con las tres identidades sin privilegio). */
    private static final List<Caso> DENEGADA = List.of(new Caso("POST", "/api/auth/elevar/otra-cosa"),
        new Caso("GET", "/api/auth/elevar/otra-cosa"));

    /** Rutas públicas: línea base para que la prueba no sea vacía. */
    private static final List<String> PUBLICAS = List.of("/api/health", "/api/categorias", "/api/marcas/publicas", "/api/productos");

    // ── Pruebas ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Controles: público es público, y las identidades con permiso no reciben 401/403 (la prueba no es vacía)")
    void controles() throws Exception {
        List<String> fallos = new ArrayList<>();
        for (String ruta : PUBLICAS) {
            int st = ejecutar("GET", ruta, null);
            if (st != 200) fallos.add("público " + ruta + " dio " + st + " (se esperaba 200)");
        }
        int admin = ejecutar("GET", "/api/admin/auditorias/x", adminToken);
        if (admin == 401 || admin == 403) fallos.add("ADMIN en /api/admin/auditorias/x dio " + admin);
        int adminDash = ejecutar("GET", "/api/admin/dashboard", adminToken);
        if (adminDash == 401 || adminDash == 403) fallos.add("ADMIN en /api/admin/dashboard dio " + adminDash);
        int emp = ejecutar("GET", "/api/admin/dashboard", tokenEmprendedor);
        if (emp == 401) fallos.add("EMPRENDEDOR en /api/admin/dashboard dio 401 (el token de la prueba no es válido)");
        assertThat(fallos).as("controles positivos").isEmpty();
    }

    @Test
    @DisplayName("Zona ADMIN: anónimo, comprador y EMPRENDEDOR nunca reciben 2xx/3xx en ninguna variante")
    void zonaAdmin() throws Exception {
        verificar("ADMIN", SOLO_ADMIN, Quien.ANONIMO, Quien.COMPRADOR, Quien.EMPRENDEDOR);
    }

    @Test
    @DisplayName("Zona vendedor (ADMIN/EMPRENDEDOR): anónimo y comprador nunca reciben 2xx/3xx en ninguna variante")
    void zonaVendedor() throws Exception {
        verificar("VENDEDOR", VENDEDOR, Quien.ANONIMO, Quien.COMPRADOR);
    }

    @Test
    @DisplayName("Zona autenticada: el anónimo nunca recibe 2xx/3xx en ninguna variante")
    void zonaAutenticada() throws Exception {
        verificar("AUTENTICADO", AUTENTICADO, Quien.ANONIMO);
    }

    @Test
    @DisplayName("denyAll (/api/auth/elevar/**): nadie sin privilegio recibe 2xx/3xx en ninguna variante")
    void zonaDenegada() throws Exception {
        verificar("DENEGADA", DENEGADA, Quien.ANONIMO, Quien.COMPRADOR, Quien.EMPRENDEDOR);
    }

    @Test
    @DisplayName("Las variantes de rutas públicas no se filtran a datos protegidos: nunca 3xx ni 5xx")
    void zonaPublicaVariantes() throws Exception {
        List<String> fallos = new ArrayList<>();
        for (String ruta : PUBLICAS) {
            for (Map.Entry<String, String> v : variantes(ruta).entrySet()) {
                int st = ejecutar("GET", v.getValue(), null);
                if (st >= 300 && st < 400 || st >= 500) {
                    fallos.add("GET " + v.getKey() + " " + v.getValue() + " -> " + st);
                }
            }
        }
        assertThat(fallos).as("variantes de rutas públicas con 3xx/5xx").isEmpty();
    }

    @Test
    @DisplayName("Spring MVC no hace match con barra final (useTrailingSlashMatch apagado), condición de la excepción")
    void barraFinalApagadaEnMvc() {
        assertThat(mappings.getPatternParser())
            .as("RequestMappingHandlerMapping debe usar PathPatternParser")
            .isNotNull();
        assertThat(mappings.getPatternParser().isMatchOptionalTrailingSeparator())
            .as("Rompe la condición de la excepción GHSA-qrf8-rpgm-gx6r: la barra final no debe coincidir con las rutas")
            .isFalse();
    }

    // ── Motor ─────────────────────────────────────────────────────────────────

    private void verificar(String zona, List<Caso> casos, Quien... identidades) throws Exception {
        List<String> fallos = new ArrayList<>();
        int total = 0;
        for (Caso caso : casos) {
            for (Map.Entry<String, String> v : variantes(caso.ruta()).entrySet()) {
                for (Quien quien : identidades) {
                    total++;
                    int st = ejecutar(caso.metodo(), v.getValue(), autorizacion(quien));
                    if (st < 400 || st >= 500) {
                        fallos.add(quien + " " + caso.metodo() + " [" + v.getKey() + "] " + v.getValue() + " -> " + st);
                    }
                }
            }
        }
        assertThat(total).as("peticiones de la zona " + zona).isGreaterThan(casos.size());
        assertThat(fallos)
            .as("HALLAZGO GRAVE zona " + zona + ": respuestas 2xx/3xx/5xx para quien no debe entrar (" + total + " peticiones)")
            .isEmpty();
    }

    private String autorizacion(Quien quien) {
        return switch (quien) {
            case ANONIMO -> null;
            case COMPRADOR -> userToken;
            case EMPRENDEDOR -> tokenEmprendedor;
        };
    }

    /** Variantes de una ruta absoluta con al menos dos segmentos (/api/x...). La clave es la etiqueta. */
    static Map<String, String> variantes(String ruta) {
        int ultima = ruta.lastIndexOf('/');
        String padre = ruta.substring(0, ultima);
        String hoja = ruta.substring(ultima + 1);
        int primera = ruta.indexOf('/', 1);
        String seg1 = primera > 0 ? ruta.substring(0, primera) : ruta;
        String resto = primera > 0 ? ruta.substring(primera) : "";
        Map<String, String> m = new LinkedHashMap<>();
        m.put("original", ruta);
        m.put("barra-final", ruta + "/");
        m.put("doble-barra-inicial", "/" + ruta);
        m.put("doble-barra-medio", primera > 0 ? seg1 + "/" + resto : ruta + "//");
        m.put("jsessionid", ruta + ";jsessionid=x");
        m.put("param-matriz-final", ruta + ";x=1");
        m.put("param-matriz-medio", seg1 + ";x=1" + resto);
        m.put("punto-codificado-%2e", padre + "/%2e/" + hoja);
        m.put("punto-codificado-%2E", padre + "/%2E/" + hoja);
        m.put("punto-doble-%2E%2E", padre + "/zz/%2E%2E/" + hoja);
        m.put("punto-literal", padre + "/./" + hoja);
        m.put("punto-doble-literal", padre + "/zz/../" + hoja);
        m.put("barra-codificada-%2F", primera > 0 ? seg1 + "%2F" + resto.substring(1) : ruta + "%2F");
        m.put("barra-codificada-%2f", padre + "%2f" + hoja);
        m.put("mayusculas", ruta.toUpperCase());
        m.put("segmento-capitalizado", primera > 0 ? seg1.substring(0, 1) + seg1.substring(1, 2).toUpperCase() + seg1.substring(2) + resto : ruta);
        m.put("segmento-2-mayusculas", resto.length() > 1 ? seg1 + "/" + resto.substring(1).toUpperCase() : ruta);
        m.put("extension-json", ruta + ".json");
        m.put("nulo-codificado", ruta + "%00");
        return m;
    }

    /** Ejecuta la petición con la cadena real. Un rechazo del firewall cuenta como 400; una excepción inesperada como 599. */
    private int ejecutar(String metodo, String rutaCruda, String autorizacion) throws Exception {
        MockHttpServletRequestBuilder b =
            MockMvcRequestBuilders.request(HttpMethod.valueOf(metodo), URI.create("http://localhost" + rutaCruda));
        if (autorizacion != null) b.header("Authorization", autorizacion);
        if (!"GET".equals(metodo) && !"DELETE".equals(metodo)) b.contentType(MediaType.APPLICATION_JSON).content("{}");
        try {
            return mockMvc.perform(b).andReturn().getResponse().getStatus();
        } catch (Exception e) {
            for (Throwable t = e; t != null; t = t.getCause()) {
                if (t instanceof RequestRejectedException) return 400;
                if (t.getCause() == t) break;
            }
            return 599;
        }
    }
}
