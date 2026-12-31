package com.hotclick.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.web.access.WebInvocationPrivilegeEvaluator;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Genera la referencia de la API desde la aplicación en marcha, sin llamar a ninguna ruta.
 * <pre>mvn test -Dtest=ReferenciaApiTest -Dhotclick.api.referencia=RUTA.md</pre>
 * Sin la propiedad queda en {@code target/api-referencia.md}.
 */
class ReferenciaApiTest extends BaseIntegrationTest {

    private static final List<String> VERBOS = List.of("GET", "POST", "PUT", "PATCH", "DELETE");

    private record Operacion(String ruta, String metodo, String controlador, String sinSesion,
                             String conSesion, String regla) {}

    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping rutas;
    @Autowired private WebInvocationPrivilegeEvaluator permisos;

    @Test
    @DisplayName("la referencia cubre todas las rutas y ninguna de /api/admin queda abierta sin sesión")
    void generaReferencia() throws IOException {
        List<Operacion> operaciones = operaciones();

        assertThat(operaciones).hasSizeGreaterThan(200);
        assertThat(operaciones)
            .filteredOn(o -> o.ruta().startsWith("/api/admin/"))
            .isNotEmpty()
            .allSatisfy(o -> assertThat(o.sinSesion()).as(o.metodo() + " " + o.ruta()).isEqualTo("no"));

        // Control del control: una ruta pública conocida tiene que salir abierta.
        assertThat(operaciones)
            .filteredOn(o -> o.ruta().equals("/api/health"))
            .isNotEmpty()
            .allSatisfy(o -> assertThat(o.sinSesion()).isEqualTo("sí"));

        Path destino = Path.of(System.getProperty("hotclick.api.referencia", "target/api-referencia.md"));
        if (destino.getParent() != null) Files.createDirectories(destino.getParent());
        Files.writeString(destino, comoMarkdown(operaciones), StandardCharsets.UTF_8);
    }

    private List<Operacion> operaciones() {
        // Con null el evaluador responde «no» sin mirar las reglas: el visitante es un anónimo.
        Authentication anonimo = new AnonymousAuthenticationToken(
            "referencia", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
        Authentication sinRoles = new UsernamePasswordAuthenticationToken("referencia", "", List.of());
        Map<String, Operacion> porClave = new TreeMap<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entrada : rutas.getHandlerMethods().entrySet()) {
            HandlerMethod manejador = entrada.getValue();
            if (!manejador.getBeanType().getName().startsWith("com.hotclick")) continue;
            Set<String> patrones = entrada.getKey().getPatternValues();
            var metodos = entrada.getKey().getMethodsCondition().getMethods();
            for (String ruta : patrones) {
                for (String metodo : metodos.isEmpty() ? List.of("*") : metodos.stream().map(Enum::name).toList()) {
                    String ejemplo = ruta.replaceAll("\\{[^/]*}", "1").replace("**", "1");
                    // Sin método declarado la ruta atiende todos: basta que uno pase para contarla abierta.
                    List<String> verbos = metodo.equals("*") ? VERBOS : List.of(metodo);
                    porClave.put(ruta + " " + metodo, new Operacion(
                        ruta, metodo, manejador.getBeanType().getSimpleName(),
                        siNo(permitida(ejemplo, verbos, anonimo)),
                        siNo(permitida(ejemplo, verbos, sinRoles)),
                        regla(manejador)));
                }
            }
        }
        return new ArrayList<>(porClave.values());
    }

    private boolean permitida(String ruta, List<String> verbos, Authentication quien) {
        return verbos.stream().anyMatch(v -> permisos.isAllowed(null, ruta, v, quien));
    }

    private static String regla(HandlerMethod manejador) {
        PreAuthorize anotacion = AnnotatedElementUtils.findMergedAnnotation(manejador.getMethod(), PreAuthorize.class);
        if (anotacion == null) {
            anotacion = AnnotatedElementUtils.findMergedAnnotation(manejador.getBeanType(), PreAuthorize.class);
        }
        return anotacion == null ? "" : "`" + anotacion.value().replace("|", "\\|") + "`";
    }

    private static String siNo(boolean valor) {
        return valor ? "sí" : "no";
    }

    private static String comoMarkdown(List<Operacion> operaciones) {
        StringBuilder md = new StringBuilder("""
            # Referencia de la API de HotClick

            Generada por `ReferenciaApiTest` desde la aplicación; no se edita a mano.

            - **Sin sesión / con sesión sin rol:** lo que deciden las reglas de ruta de Spring Security.
            - **Regla del método:** `@PreAuthorize`, que se aplica además.
            - No refleja los controles dentro del código (negocio dueño del dato, plan, capacidades del equipo).

            """);
        md.append("Operaciones: ").append(operaciones.size()).append("\n");
        String grupo = "";
        for (Operacion o : operaciones) {
            String[] partes = o.ruta().split("/");
            String actual = partes.length > 2 ? "/" + partes[1] + "/" + partes[2] : o.ruta();
            if (!actual.equals(grupo)) {
                grupo = actual;
                md.append("\n## ").append(grupo)
                  .append("\n\n| Método | Ruta | Sin sesión | Con sesión sin rol | Regla del método | Controlador |")
                  .append("\n|---|---|---|---|---|---|\n");
            }
            md.append("| ").append(o.metodo()).append(" | `").append(o.ruta()).append("` | ")
              .append(o.sinSesion()).append(" | ").append(o.conSesion()).append(" | ")
              .append(o.regla()).append(" | ").append(o.controlador()).append(" |\n");
        }
        return md.toString();
    }
}
