package com.hotclick.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("EstadoSeguridadService")
class EstadoSeguridadServiceTest {

    @TempDir
    Path carpeta;

    private EstadoSeguridadService servicio() {
        return new EstadoSeguridadService(carpeta.toString(), "", new ObjectMapper());
    }

    private void marca(String nombre, Instant cuando) throws IOException {
        Files.writeString(carpeta.resolve(nombre), cuando.toString() + "\n");
    }

    @Test
    @DisplayName("sin marcas no afirma que haya respaldo")
    void sinDato() {
        assertThat(servicio().respaldo().estado()).isEqualTo("SIN_DATO");
    }

    @Test
    @DisplayName("al día, atrasado o fallido según las marcas")
    void estados() throws IOException {
        marca("respaldo-ok", Instant.now().minus(Duration.ofHours(2)));
        assertThat(servicio().respaldo().estado()).isEqualTo("AL_DIA");

        marca("respaldo-fallo", Instant.now().minus(Duration.ofHours(1)));
        assertThat(servicio().respaldo().estado()).isEqualTo("FALLO");

        marca("respaldo-ok", Instant.now());
        assertThat(servicio().respaldo().estado()).isEqualTo("AL_DIA");

        Files.delete(carpeta.resolve("respaldo-fallo"));
        marca("respaldo-ok", Instant.now().minus(Duration.ofDays(3)));
        assertThat(servicio().respaldo().estado()).isEqualTo("ATRASADO");
    }

    @Test
    @DisplayName("traduce la corrida de GitHub y ante cualquier otra cosa dice sin dato")
    void dependencias() {
        Instant ayer = Instant.now().minus(Duration.ofDays(1));

        assertThat(conRepo().interpretar(respuesta(corrida("success", "push", REPO, ayer))).estado()).isEqualTo("OK");
        assertThat(conRepo().interpretar(respuesta(corrida("failure", "schedule", REPO, ayer))).estado()).isEqualTo("REVISAR");
        assertThat(conRepo().interpretar(respuesta(corrida("cancelled", "push", REPO, ayer))).estado()).isEqualTo("SIN_DATO");
        assertThat(conRepo().interpretar("{}").estado()).isEqualTo("SIN_DATO");
        assertThat(conRepo().interpretar("no es json").estado()).isEqualTo("SIN_DATO");
        assertThat(servicio().dependencias().estado()).isEqualTo("SIN_DATO");
    }

    @Test
    @DisplayName("no toma corridas de pull request ni de otro repositorio")
    void soloCorridasPropias() {
        Instant ahora = Instant.now();
        String ajena = corrida("success", "pull_request", "otro/r", ahora);
        String propiaDePr = corrida("success", "pull_request", REPO, ahora);
        String deOtroRepo = corrida("success", "push", "otro/r", ahora);
        String principal = corrida("failure", "push", REPO, ahora);

        assertThat(conRepo().interpretar(respuesta(ajena, propiaDePr, deOtroRepo, principal)).estado()).isEqualTo("REVISAR");
        assertThat(conRepo().interpretar(respuesta(ajena, deOtroRepo)).estado()).isEqualTo("SIN_DATO");
    }

    @Test
    @DisplayName("una revisión correcta pero vieja no se muestra como correcta")
    void revisionVieja() {
        Instant vieja = Instant.now().minus(Duration.ofDays(30));

        assertThat(conRepo().interpretar(respuesta(corrida("success", "schedule", REPO, vieja))).estado()).isEqualTo("ATRASADO");
    }

    private static final String REPO = "o/r";

    private EstadoSeguridadService conRepo() {
        return new EstadoSeguridadService(carpeta.toString(), REPO, new ObjectMapper());
    }

    private static String corrida(String conclusion, String evento, String origen, Instant cuando) {
        return """
            {"conclusion":"%s","event":"%s","head_repository":{"full_name":"%s"},"updated_at":"%s",
            "html_url":"https://github.com/o/r/actions/runs/1"}""".formatted(conclusion, evento, origen, cuando);
    }

    private static String respuesta(String... corridas) {
        return "{\"workflow_runs\":[" + String.join(",", corridas) + "]}";
    }
}
