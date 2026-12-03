package com.hotclick.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * V267 con PostgreSQL 18 real (Testcontainers, mismo patrón que {@code FlywayBaseVaciaPostgresTest}).
 * Se corre con Flyway igual que en la base viva: baseline en 266 y solo V267 pendiente.
 * <ul>
 *   <li>Base sin tabla y con la secuencia huérfana (como la base viva): la crea, reusa la secuencia y queda
 *       idéntica a lo que dejan V62 + V64.</li>
 *   <li>Base que ya tiene la tabla (V62 + V64 reales): no-op, la tabla y sus datos no cambian.</li>
 *   <li>Aplicar el SQL dos veces: la segunda no cambia nada.</li>
 *   <li>Postgres sin pgvector: falla con un mensaje claro y no deja nada a medias.</li>
 * </ul>
 * En CI (env CI=true) Docker es obligatorio; local sin Docker se salta.
 */
class V267RecrearEmbeddingsPostgresTest {

    private static final Path DIR = Path.of("src/main/resources/db/migration");
    private static final Path V62 = DIR.resolve("V62__pgvector_embeddings.sql");
    private static final Path V64 = DIR.resolve("V64__voyage_embedding_512.sql");
    private static final Path V267 = DIR.resolve("V267__recrear_embeddings_si_falta.sql");
    private static final String TABLA = "hot_click_producto_embedding_tb";
    private static final String SECUENCIA = "hot_click_producto_embedding_tb_id_embedding_seq";
    private static final String VECTOR_512 = "('[' || repeat('0.1,', 511) || '0.1]')::vector(512)";

    private static PostgreSQLContainer<?> conPgvector;
    private static PostgreSQLContainer<?> sinPgvector;

    @BeforeAll
    static void arrancar() {
        boolean docker = DockerClientFactory.instance().isDockerAvailable();
        if (!docker && "true".equalsIgnoreCase(System.getenv("CI"))) {
            throw new IllegalStateException("CI sin Docker: V267RecrearEmbeddingsPostgresTest no puede correr");
        }
        assumeTrue(docker, "Docker no disponible: test de V267 sobre Postgres no corrido");
        conPgvector = new PostgreSQLContainer<>(DockerImageName.parse("pgvector/pgvector:pg18")
            .asCompatibleSubstituteFor("postgres"));
        sinPgvector = new PostgreSQLContainer<>(DockerImageName.parse("postgres:18-alpine")
            .asCompatibleSubstituteFor("postgres"));
        conPgvector.start();
        sinPgvector.start();
    }

    @AfterAll
    static void parar() {
        if (conPgvector != null) {
            conPgvector.stop();
        }
        if (sinPgvector != null) {
            sinPgvector.stop();
        }
    }

    // ── casos ────────────────────────────────────────────────────────────────

    @Test
    void sinTablaComoLaBaseVivaLaCreaReusaLaSecuenciaYQuedaIgualQueV62MasV64() throws IOException {
        JdbcTemplate prod = baseConTablasPadre(conPgvector);
        prod.execute("CREATE SEQUENCE " + SECUENCIA);
        prod.execute("SELECT setval('" + SECUENCIA + "', 41)");

        MigrateResult r = migrarComoApp(prod);

        assertThat(r.success).isTrue();
        assertThat(r.migrations).extracting(m -> m.version).containsExactly("267");
        assertThat(existeTabla(prod)).isTrue();
        // Reusa la secuencia huérfana: siguiente id 42, y la secuencia queda ligada a la columna.
        long id = insertarEmbedding(prod);
        assertThat(id).isEqualTo(42L);
        assertThat(prod.queryForObject("SELECT pg_get_serial_sequence(?, 'id_embedding')", String.class, TABLA))
            .isEqualTo("public." + SECUENCIA);
        // UNIQUE (fk_id_producto) y FK con ON DELETE CASCADE como en V62.
        assertThatThrownBy(() -> insertarEmbedding(prod)).hasMessageContaining("uq_embedding_producto");
        prod.update("DELETE FROM hot_click_producto_tb WHERE id_producto = 1");
        assertThat(contarFilas(prod)).isZero();

        // Misma definición que una base donde V62 + V64 sí corrieron.
        JdbcTemplate referencia = baseConTablasPadre(conPgvector);
        referencia.execute(Files.readString(V62));
        referencia.execute(Files.readString(V64));
        assertThat(definicion(prod)).isEqualTo(definicion(referencia));
    }

    @Test
    void sinTablaNiSecuenciaLaCrea() throws IOException {
        JdbcTemplate jdbc = baseConTablasPadre(conPgvector);

        assertThat(migrarComoApp(jdbc).success).isTrue();

        assertThat(existeTabla(jdbc)).isTrue();
        assertThat(insertarEmbedding(jdbc)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT pg_get_serial_sequence(?, 'id_embedding')", String.class, TABLA))
            .isEqualTo("public." + SECUENCIA);
    }

    @Test
    void conTablaYaCreadaPorV62YV64EsNoOp() throws IOException {
        JdbcTemplate jdbc = baseConTablasPadre(conPgvector);
        jdbc.execute(Files.readString(V62));
        jdbc.execute(Files.readString(V64));
        long id = insertarEmbedding(jdbc);
        Map<String, Object> antes = definicion(jdbc);
        long oidAntes = oidTabla(jdbc);

        MigrateResult r = migrarComoApp(jdbc);

        assertThat(r.success).isTrue();
        assertThat(r.migrations).extracting(m -> m.version).containsExactly("267");
        assertThat(definicion(jdbc)).isEqualTo(antes);
        assertThat(oidTabla(jdbc)).isEqualTo(oidAntes);
        assertThat(contarFilas(jdbc)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT id_embedding FROM " + TABLA, Long.class)).isEqualTo(id);
    }

    @Test
    void aplicarDosVecesEsNoOp() throws IOException {
        JdbcTemplate jdbc = baseConTablasPadre(conPgvector);
        jdbc.execute("CREATE SEQUENCE " + SECUENCIA);
        assertThat(migrarComoApp(jdbc).success).isTrue();
        insertarEmbedding(jdbc);
        Map<String, Object> antes = definicion(jdbc);
        long oidAntes = oidTabla(jdbc);

        jdbc.execute(Files.readString(V267));

        assertThat(definicion(jdbc)).isEqualTo(antes);
        assertThat(oidTabla(jdbc)).isEqualTo(oidAntes);
        assertThat(contarFilas(jdbc)).isEqualTo(1);
    }

    @Test
    void sinPgvectorFallaConMensajeClaroYNoDejaNadaAMedias() {
        JdbcTemplate jdbc = baseConTablasPadre(sinPgvector);
        jdbc.execute("CREATE SEQUENCE " + SECUENCIA);
        jdbc.execute("SELECT setval('" + SECUENCIA + "', 41)");

        assertThatThrownBy(() -> migrarComoApp(jdbc))
            .hasMessageContaining("V267")
            .hasMessageContaining("pgvector");

        assertThat(existeTabla(jdbc)).isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_extension WHERE extname = 'vector'", Integer.class))
            .isZero();
        assertThat(jdbc.queryForObject("SELECT last_value FROM " + SECUENCIA, Long.class)).isEqualTo(41L);
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM flyway_schema_history WHERE version = '267' AND success", Integer.class)).isZero();
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /** Base nueva por test con las dos tablas a las que apuntan las FKs. */
    private static JdbcTemplate baseConTablasPadre(PostgreSQLContainer<?> pg) {
        String nombre = "hc_v267_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        new JdbcTemplate(new DriverManagerDataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword()))
            .execute("CREATE DATABASE " + nombre);
        String url = pg.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + nombre + "$1");
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(url, pg.getUsername(), pg.getPassword()));
        jdbc.execute("CREATE TABLE hot_click_empresa_tb (id_empresa BIGSERIAL PRIMARY KEY)");
        jdbc.execute("CREATE TABLE hot_click_producto_tb (id_producto BIGSERIAL PRIMARY KEY)");
        jdbc.execute("INSERT INTO hot_click_empresa_tb DEFAULT VALUES");
        jdbc.execute("INSERT INTO hot_click_producto_tb DEFAULT VALUES");
        return jdbc;
    }

    /** Flyway como la base viva: historial en V266, solo V267 pendiente. */
    private static MigrateResult migrarComoApp(JdbcTemplate jdbc) {
        DataSource ds = jdbc.getDataSource();
        return Flyway.configure()
            .dataSource(ds)
            .locations("classpath:db/migration")
            .baselineOnMigrate(true)
            .baselineVersion("266")
            .target("267")
            .validateOnMigrate(true)
            .outOfOrder(false)
            .load()
            .migrate();
    }

    private static long insertarEmbedding(JdbcTemplate jdbc) {
        return jdbc.queryForObject("INSERT INTO " + TABLA
            + " (fk_id_producto, fk_id_empresa, texto_indexado, embedding) VALUES (1, 1, 'texto', " + VECTOR_512
            + ") RETURNING id_embedding", Long.class);
    }

    private static boolean existeTabla(JdbcTemplate jdbc) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, TABLA));
    }

    private static int contarFilas(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT count(*) FROM " + TABLA, Integer.class);
    }

    private static long oidTabla(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT ?::regclass::oid::bigint", Long.class, TABLA);
    }

    /** Columnas (en orden), restricciones, índices y secuencias de la tabla de embeddings. */
    private static Map<String, Object> definicion(JdbcTemplate jdbc) {
        List<Map<String, Object>> columnas = jdbc.queryForList("""
            SELECT a.attname, format_type(a.atttypid, a.atttypmod) AS tipo, a.attnotnull,
                   pg_get_expr(d.adbin, d.adrelid) AS defecto
              FROM pg_attribute a
              LEFT JOIN pg_attrdef d ON d.adrelid = a.attrelid AND d.adnum = a.attnum
             WHERE a.attrelid = ?::regclass AND a.attnum > 0 AND NOT a.attisdropped
             ORDER BY a.attnum""", TABLA);
        List<Map<String, Object>> restricciones = jdbc.queryForList("""
            SELECT conname, pg_get_constraintdef(oid) AS def
              FROM pg_constraint WHERE conrelid = ?::regclass ORDER BY conname""", TABLA);
        List<Map<String, Object>> indices = jdbc.queryForList(
            "SELECT indexname, indexdef FROM pg_indexes WHERE tablename = ? ORDER BY indexname", TABLA);
        List<Map<String, Object>> secuencias = jdbc.queryForList("""
            SELECT sequencename, data_type::text AS tipo, start_value, increment_by, min_value, max_value, cache_size
              FROM pg_sequences WHERE sequencename LIKE 'hot_click_producto_embedding%' ORDER BY sequencename""");
        return Map.of("columnas", columnas, "restricciones", restricciones, "indices", indices,
            "secuencias", secuencias);
    }
}
