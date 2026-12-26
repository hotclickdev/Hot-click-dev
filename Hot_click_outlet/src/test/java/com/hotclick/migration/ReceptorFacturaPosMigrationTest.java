package com.hotclick.migration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("V309 - receptor de la factura en pedido y sesión QR: aditiva, idempotente y espejada en Actualizado.sql")
class ReceptorFacturaPosMigrationTest {

    private static final Path MIGRACION =
        Path.of("src/main/resources/db/migration/V309__receptor_factura_pos.sql");

    private static String codigo(Path archivo) throws Exception {
        return Files.readString(archivo).lines().filter(l -> !l.trim().startsWith("--"))
            .reduce("", (a, b) -> a + "\n" + b).replaceAll("\\s+", " ").trim();
    }

    @Test
    @DisplayName("Solo agrega columnas NULL con IF NOT EXISTS; nada se borra ni se vuelve obligatorio")
    void aditivaEIdempotente() throws Exception {
        String sql = codigo(MIGRACION);
        assertThat(sql).contains("SET LOCAL lock_timeout = '5s';");
        for (String tabla : new String[] {"hot_click_pedido_tb", "hot_click_pos_qr_sesion_tb"}) {
            // Un único ALTER por tabla con las cuatro columnas.
            assertThat(sql.split("ALTER TABLE " + tabla + " ", -1)).hasSize(2);
            for (String col : new String[] {"tipo VARCHAR(2)", "identificacion VARCHAR(20)", "nombre VARCHAR(100)", "correo VARCHAR(160)"}) {
                assertThat(sql).contains("ADD COLUMN IF NOT EXISTS receptor_factura_" + col + " NULL");
            }
        }
        assertThat(sql.split("ALTER TABLE ", -1)).hasSize(3);
        assertThat(sql).doesNotContainIgnoringCase("DROP ").doesNotContainIgnoringCase("NOT NULL")
            .doesNotContainIgnoringCase("UPDATE ").doesNotContainIgnoringCase("DELETE ");
    }

    @Test
    @DisplayName("El mismo SQL está en Actualizado.sql")
    void espejadaEnActualizado() throws Exception {
        assertThat(codigo(Path.of("Actualizado.sql"))).contains(codigo(MIGRACION));
    }
}
