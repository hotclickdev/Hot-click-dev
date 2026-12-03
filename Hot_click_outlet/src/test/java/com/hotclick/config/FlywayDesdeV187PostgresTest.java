package com.hotclick.config;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import javax.sql.DataSource;
import java.io.File;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Ensayo de actualización en dos etapas sobre Postgres vacío (Testcontainers, pgvector como prod, sin datos reales):
 * base vacía hasta V187 y después, con otra corrida de Flyway, hasta la última versión del classpath.
 * Reproduce una base que quedó en V187 y se actualiza de golpe: sin errores, sin pendientes y con
 * validate() en verde (checksums del classpath = historial). Local sin Docker: se salta, salvo
 * {@code -Dhotclick.it.pg.url=jdbc:postgresql://...} (servidor desechable con pgvector).
 */
class FlywayDesdeV187PostgresTest {

    private static final String ETAPA_1 = "187";

    private static PostgreSQLContainer<?> pg;
    private static String adminUrl;
    private static String user;
    private static String pass;

    @BeforeAll
    static void arrancar() {
        String externo = System.getProperty("hotclick.it.pg.url");
        if (externo != null && !externo.isBlank()) {
            adminUrl = externo;
            user = System.getProperty("hotclick.it.pg.user", "postgres");
            pass = System.getProperty("hotclick.it.pg.password", "");
            return;
        }
        boolean docker = DockerClientFactory.instance().isDockerAvailable();
        if (!docker && "true".equalsIgnoreCase(System.getenv("CI"))) {
            throw new IllegalStateException("CI sin Docker: FlywayDesdeV187PostgresTest no puede correr");
        }
        assumeTrue(docker, "Docker no disponible: ensayo de Flyway V187 -> última no corrido");
        pg = new PostgreSQLContainer<>(DockerImageName.parse("pgvector/pgvector:pg17")
            .asCompatibleSubstituteFor("postgres"));
        pg.start();
        adminUrl = pg.getJdbcUrl();
        user = pg.getUsername();
        pass = pg.getPassword();
    }

    @AfterAll
    static void parar() {
        if (pg != null) {
            pg.stop();
        }
    }

    private static DataSource baseNueva() {
        String nombre = "hc_v187_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        new JdbcTemplate(new DriverManagerDataSource(adminUrl, user, pass)).execute("CREATE DATABASE " + nombre);
        String url = adminUrl.replaceFirst("/[^/?]+(\\?|$)", "/" + nombre + "$1");
        return new DriverManagerDataSource(url, user, pass);
    }

    /** Misma configuración Flyway que application.properties, con un tope opcional. */
    private static Flyway flyway(DataSource ds, String target) {
        return Flyway.configure()
            .dataSource(ds)
            .locations("classpath:db/migration")
            .baselineOnMigrate(false)
            .baselineVersion("1")
            .validateOnMigrate(true)
            .outOfOrder(false)
            .target(target)
            .load();
    }

    private static Integer versionMaxima(JdbcTemplate jdbc) {
        return jdbc.queryForObject(
            "SELECT MAX(CAST(split_part(version, '.', 1) AS INTEGER)) FROM flyway_schema_history WHERE success", Integer.class);
    }

    @Test
    void baseVaciaHastaV187YDespuesHastaLaUltima_sinErroresNiChecksums() {
        DataSource ds = baseNueva();
        JdbcTemplate jdbc = new JdbcTemplate(ds);

        // Etapa 1: esquema base + V2..V70 + hook, y luego V71..V187.
        FlywayRepairConfig.bootstrapBaseVacia(flyway(ds, "latest"));
        flyway(ds, ETAPA_1).migrate();
        assertEquals(Integer.valueOf(ETAPA_1), versionMaxima(jdbc), "la etapa 1 queda en V" + ETAPA_1);
        assertTrue(flyway(ds, ETAPA_1).validateWithResult().validationSuccessful, "validate() en V" + ETAPA_1);

        // Etapa 2: otra corrida, como un arranque nuevo de la app, hasta la última.
        int ejecutadas = flyway(ds, "latest").migrate().migrationsExecuted;
        assertTrue(ejecutadas > 0, "la etapa 2 aplica las migraciones posteriores a V" + ETAPA_1);

        List<String> archivos = List.of(new File("src/main/resources/db/migration").list());
        assertEquals(FlywayRepairConfig.ultimaVersionMigracion(archivos), versionMaxima(jdbc), "queda en la última");
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE NOT success", Integer.class));
        assertEquals(0, jdbc.queryForObject(
            "SELECT COUNT(*) FROM flyway_schema_history WHERE type = 'SQL' AND checksum IS NULL", Integer.class));
        assertEquals(0, flyway(ds, "latest").info().pending().length, "sin pendientes");
        assertTrue(flyway(ds, "latest").validateWithResult().validationSuccessful, "validate() sin errores de checksum");
        assertEquals(0, flyway(ds, "latest").migrate().migrationsExecuted, "un tercer migrate no reaplica nada");
    }
}
