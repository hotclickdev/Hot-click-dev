package com.hotclick.migration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("V305 - fk_id_usuario en hot_click_ai_mensaje_tb: aditiva, idempotente y espejada en Actualizado.sql")
class AiMensajeUsuarioMigrationTest {

    private static String sinComentarios(String sql) {
        return sql.lines().filter(l -> !l.trim().startsWith("--")).reduce("", (a, b) -> a + "\n" + b);
    }

    @Test
    @DisplayName("Solo agrega columna nula e índice, con IF NOT EXISTS, sin DO $$ ni borrados")
    void aditivaEIdempotente() throws Exception {
        String codigo = sinComentarios(Files.readString(
            Path.of("src/main/resources/db/migration/V305__ai_mensaje_usuario.sql")));
        assertThat(codigo).containsPattern("(?i)ADD\\s+COLUMN\\s+IF\\s+NOT\\s+EXISTS\\s+fk_id_usuario\\s+BIGINT\\s+REFERENCES\\s+hot_click_usuario_tb\\(id_usuario\\)\\s+ON\\s+DELETE\\s+SET\\s+NULL");
        assertThat(codigo).containsPattern("(?i)CREATE\\s+INDEX\\s+IF\\s+NOT\\s+EXISTS");
        assertThat(codigo).doesNotContainPattern("(?i)NOT\\s+NULL");
        assertThat(codigo).doesNotContain("$$");
        assertThat(codigo).doesNotContainPattern("(?i)\\b(DROP|TRUNCATE|UPDATE|DO)\\b|(?i)DELETE\\s+FROM");
    }

    @Test
    @DisplayName("El mismo SQL está en Actualizado.sql")
    void espejadaEnActualizado() throws Exception {
        String mig = sinComentarios(Files.readString(
            Path.of("src/main/resources/db/migration/V305__ai_mensaje_usuario.sql"))).replaceAll("\\s+", " ").trim();
        String act = sinComentarios(Files.readString(Path.of("Actualizado.sql"))).replaceAll("\\s+", " ");
        assertThat(act).contains(mig);
    }
}
