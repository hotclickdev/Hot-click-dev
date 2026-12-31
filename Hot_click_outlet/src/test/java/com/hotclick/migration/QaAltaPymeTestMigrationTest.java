package com.hotclick.migration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("V235 excepción QA PYME TEST: tabla vacía, sin fixture y sin tocar datos vivos")
class QaAltaPymeTestMigrationTest {

    @Test
    @DisplayName("V235 solo crea la tabla vacía: no inserta el correo de QA ni borra negocios")
    void aditivaSinFixture() throws IOException {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V235__qa_alta_pyme_test.sql"));
        String ejecutable = sql.lines().filter(l -> !l.trim().startsWith("--"))
            .reduce("", (a, b) -> a + "\n" + b).toUpperCase();
        assertThat(ejecutable).contains("CREATE TABLE IF NOT EXISTS HOT_CLICK_QA_ALTA_PYME_TEST_TB");
        assertThat(ejecutable).contains("CREATE UNIQUE INDEX IF NOT EXISTS UQ_QA_ALTA_PYME_TEST_CORREO");
        assertThat(ejecutable).contains("CREATE UNIQUE INDEX IF NOT EXISTS UQ_QA_ALTA_PYME_TEST_EMPRESA");
        assertThat(ejecutable).contains("WHERE EMPRESA_ID IS NOT NULL");
        assertThat(ejecutable).doesNotContain("INSERT").doesNotContain("QA.SIM.ALTA")
            .doesNotContain("DROP ").doesNotContain("DELETE ").doesNotContain("TRUNCATE").doesNotContain("UPDATE ");
        assertThat(sql).doesNotContain("qa.sim.alta20261108@hotclick.test")
            .doesNotContain("qa.pyme.demo").doesNotContain("emp13").doesNotContain("emp20");
    }

    @Test
    @DisplayName("V235 es el único archivo con ese número")
    void unicaConEseNumero() {
        String[] archivos = Path.of("src/main/resources/db/migration").toFile()
            .list((d, n) -> n.startsWith("V235__"));
        assertThat(archivos).containsExactly("V235__qa_alta_pyme_test.sql");
    }
}
