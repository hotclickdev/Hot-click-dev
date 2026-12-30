package com.hotclick.migration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("V308 - apariencia de la tienda en hot_click_empresa_tb: aditiva, idempotente y espejada en Actualizado.sql")
class EmpresaAparienciaTiendaMigrationTest {

    private static final Path MIGRACION =
        Path.of("src/main/resources/db/migration/V308__empresa_apariencia_tienda.sql");

    private static String codigo(Path archivo) throws Exception {
        return Files.readString(archivo).lines().filter(l -> !l.trim().startsWith("--"))
            .reduce("", (a, b) -> a + "\n" + b).replaceAll("\\s+", " ").trim();
    }

    @Test
    @DisplayName("Solo agrega tres columnas; las tiendas existentes quedan sin tema ni fondo")
    void aditivaEIdempotente() throws Exception {
        String tabla = "ALTER TABLE hot_click_empresa_tb ADD COLUMN IF NOT EXISTS ";
        assertThat(codigo(MIGRACION)).isEqualTo(tabla + "tema_tienda VARCHAR(40) NULL; "
            + tabla + "fondo_tienda_url VARCHAR(500) NULL; "
            + tabla + "fondo_tienda_modo VARCHAR(12) NOT NULL DEFAULT 'cubrir';");
    }

    @Test
    @DisplayName("El mismo SQL está en Actualizado.sql")
    void espejadaEnActualizado() throws Exception {
        assertThat(codigo(Path.of("Actualizado.sql"))).contains(codigo(MIGRACION));
    }
}
