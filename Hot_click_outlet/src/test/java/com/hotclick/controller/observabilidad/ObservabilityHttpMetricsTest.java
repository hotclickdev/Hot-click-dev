package com.hotclick.controller.observabilidad;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Observabilidad — circuit breakers del panel")
class ObservabilityHttpMetricsTest {

    private static final Pattern ANOTACION =
        Pattern.compile("@CircuitBreaker\\(\\s*name\\s*=\\s*\"([^\"]+)\"");

    private final CircuitBreakerRegistry registry = CircuitBreakerRegistry.ofDefaults();

    private Map<String, Object> reportar() {
        ObservabilityHttpMetrics metrics = new ObservabilityHttpMetrics();
        ReflectionTestUtils.setField(metrics, "circuitBreakerRegistry", registry);
        return metrics.circuitBreakers();
    }

    @Test
    @DisplayName("reporta exactamente los circuit breakers anotados en el código")
    void reportaLosNombresAnotados() throws IOException {
        assertThat(reportar().keySet()).containsExactlyInAnyOrderElementsOf(nombresAnotados());
    }

    @Test
    @DisplayName("el estado sale de la instancia real del registro")
    void reflejaElEstadoDelRegistro() {
        registry.circuitBreaker("s3").transitionToOpenState();

        assertThat(reportar().get("s3"))
            .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
            .containsEntry("estado", "OPEN");
    }

    private static Set<String> nombresAnotados() throws IOException {
        Set<String> nombres = new TreeSet<>();
        try (Stream<Path> archivos = Files.walk(Path.of("src/main/java"))) {
            for (Path archivo : archivos.filter(p -> p.toString().endsWith(".java")).toList()) {
                var matcher = ANOTACION.matcher(Files.readString(archivo, StandardCharsets.UTF_8));
                while (matcher.find()) {
                    nombres.add(matcher.group(1));
                }
            }
        }
        return nombres;
    }
}
