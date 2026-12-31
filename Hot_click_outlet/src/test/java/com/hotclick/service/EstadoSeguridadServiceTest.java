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
        String corrida = "{\"workflow_runs\":[{\"conclusion\":\"%s\",\"updated_at\":\"2026-12-30T10:00:00Z\","
            + "\"html_url\":\"https://github.com/o/r/actions/runs/1\"}]}";

        assertThat(servicio().interpretar(corrida.formatted("success")).estado()).isEqualTo("OK");
        assertThat(servicio().interpretar(corrida.formatted("failure")).estado()).isEqualTo("REVISAR");
        assertThat(servicio().interpretar(corrida.formatted("cancelled")).estado()).isEqualTo("SIN_DATO");
        assertThat(servicio().interpretar("{}").estado()).isEqualTo("SIN_DATO");
        assertThat(servicio().interpretar("no es json").estado()).isEqualTo("SIN_DATO");
        assertThat(servicio().dependencias().estado()).isEqualTo("SIN_DATO");
    }
}
