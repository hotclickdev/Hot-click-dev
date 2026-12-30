package com.hotclick.migration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("V307 - oculta_por_plataforma en hot_click_empresa_tb: aditiva, idempotente y espejada en Actualizado.sql")
class EmpresaOcultaPorPlataformaMigrationTest {

    private static final Path MIGRACION =
        Path.of("src/main/resources/db/migration/V307__empresa_oculta_por_plataforma.sql");

    private static String codigo(Path archivo) throws Exception {
        return Files.readString(archivo).lines().filter(l -> !l.trim().startsWith("--"))
            .reduce("", (a, b) -> a + "\n" + b).replaceAll("\\s+", " ").trim();
    }

    @Test
    @DisplayName("Solo agrega la columna, en FALSE para las tiendas existentes")
    void aditivaEIdempotente() throws Exception {
        assertThat(codigo(MIGRACION)).isEqualTo("ALTER TABLE hot_click_empresa_tb "
            + "ADD COLUMN IF NOT EXISTS oculta_por_plataforma BOOLEAN NOT NULL DEFAULT FALSE;");
    }

    @Test
    @DisplayName("El mismo SQL está en Actualizado.sql")
    void espejadaEnActualizado() throws Exception {
        assertThat(codigo(Path.of("Actualizado.sql"))).contains(codigo(MIGRACION));
    }
}
