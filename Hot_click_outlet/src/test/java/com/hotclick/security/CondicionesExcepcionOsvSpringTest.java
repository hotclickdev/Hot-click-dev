package com.hotclick.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guarda de las condiciones de la excepción osv GHSA-qrf8-rpgm-gx6r (CVE-2026-59414, Spring Boot 3.5.x sin parche):
 * no actuator, no EndpointRequest/PathRequest, no useTrailingSlashMatch(true). Lee classpath, pom.xml y fuentes de
 * src/main; no levanta Spring. Si falla, la excepción del allowlist deja de valer y hay que reevaluar o migrar.
 */
@DisplayName("Condiciones de la excepción osv GHSA-qrf8-rpgm-gx6r")
class CondicionesExcepcionOsvSpringTest {

    private static final String MOTIVO = " Rompe la condición de la excepción GHSA-qrf8-rpgm-gx6r (CVE-2026-59414) en "
        + "scripts/eng-gates/osv-deps-allowlist.json: reevaluar la excepción o migrar a Spring Boot 4.0.10+/4.1.3+.";

    private static final Path FUENTES = Path.of("src", "main", "java");
    private static final Path POM = Path.of("pom.xml");

    @Test
    @DisplayName("spring-boot-actuator no está en el classpath")
    void actuatorFueraDelClasspath() {
        for (String clase : List.of(
            "org.springframework.boot.actuate.autoconfigure.security.servlet.EndpointRequest",
            "org.springframework.boot.actuate.endpoint.annotation.Endpoint",
            "org.springframework.boot.actuate.health.HealthEndpoint")) {
            assertThat(existe(clase)).as("clase " + clase + " en el classpath." + MOTIVO).isFalse();
        }
    }

    @Test
    @DisplayName("pom.xml no declara spring-boot-starter-actuator ni spring-boot-actuator*")
    void pomSinActuator() throws IOException {
        assertThat(POM).as("pom.xml (la prueba corre desde Hot_click_outlet)").exists();
        String pom = Files.readString(POM, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
        assertThat(pom).as("dependencia actuator en pom.xml." + MOTIVO)
            .doesNotContainPattern("<artifactId>\\s*spring-boot-(starter-)?actuator[^<]*</artifactId>");
    }

    @Test
    @DisplayName("El código no usa EndpointRequest, PathRequest ni activa la coincidencia con barra final")
    void fuentesSinMatchersDeBootNiTrailingSlash() throws IOException {
        assertThat(FUENTES).as("src/main/java (la prueba corre desde Hot_click_outlet)").exists();
        List<String> hallazgos = new ArrayList<>();
        buscar(Pattern.compile("\\bEndpointRequest\\b"), "usa EndpointRequest", hallazgos);
        buscar(Pattern.compile("\\bPathRequest\\b"), "usa PathRequest", hallazgos);
        buscar(Pattern.compile("[sS]etUseTrailingSlashMatch\\s*\\(\\s*(?!false\\b)"), "activa setUseTrailingSlashMatch(true)", hallazgos);
        buscar(Pattern.compile("\\.useTrailingSlashMatch\\s*\\(\\s*true"), "activa useTrailingSlashMatch(true)", hallazgos);
        buscar(Pattern.compile("setMatchOptionalTrailingSeparator\\s*\\(\\s*true"), "activa MatchOptionalTrailingSeparator(true)", hallazgos);
        assertThat(hallazgos).as("fuentes que rompen la excepción." + MOTIVO).isEmpty();
    }

    @Test
    @DisplayName("La propia guarda detecta cada patrón prohibido (no es vacía)")
    void laGuardaDetecta() {
        assertThat(Pattern.compile("\\bEndpointRequest\\b").matcher("EndpointRequest.toAnyEndpoint()").find()).isTrue();
        assertThat(Pattern.compile("\\bPathRequest\\b").matcher("PathRequest.toStaticResources()").find()).isTrue();
        Pattern barra = Pattern.compile("[sS]etUseTrailingSlashMatch\\s*\\(\\s*(?!false\\b)");
        assertThat(barra.matcher("c.setUseTrailingSlashMatch(true)").find()).isTrue();
        assertThat(barra.matcher("c.setUseTrailingSlashMatch(false)").find()).isFalse();
    }

    private static boolean existe(String clase) {
        try {
            Class.forName(clase, false, CondicionesExcepcionOsvSpringTest.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    private static void buscar(Pattern patron, String que, List<String> hallazgos) throws IOException {
        try (Stream<Path> arch = Files.walk(FUENTES)) {
            for (Path p : (Iterable<Path>) arch.filter(f -> f.toString().endsWith(".java"))::iterator) {
                String[] lineas = Files.readString(p, StandardCharsets.UTF_8).split("\\R");
                for (int i = 0; i < lineas.length; i++) {
                    String l = lineas[i].strip();
                    if (l.startsWith("//") || l.startsWith("*") || l.startsWith("/*")) continue; // comentarios
                    if (patron.matcher(l).find()) hallazgos.add(p + ":" + (i + 1) + " " + que);
                }
            }
        }
    }
}
