package com.hotclick.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * M-QR (V278) sobre PostgreSQL real: tabla de cobros por QR de paradas, un solo QR abierto por pedido.
 *
 * <p>Schema propio {@value #SCHEMA}, recreado en cada test. Se crea a mano lo mínimo a lo que apuntan las FK
 * (pedido y ruta de reparto, V277 sintético) y Flyway baselinea en 277 con la misma configuración que la app.
 * V278 se aplica desde el archivo real del classpath.
 */
@EnabledIfEnvironmentVariable(named = "HC_PG_TEST_URL", matches = ".+")
@DisplayName("PostgreSQL: V278 cobro por QR de paradas (M-QR)")
class CobroQrParadaFlywayPostgresTest {

    static final String SCHEMA = "hc_cobro_qr_flyway";
    private static final String OBJETIVO = "278";

    private JdbcTemplate admin;
    private JdbcTemplate jdbc;
    private DataSource ds;

    @BeforeEach
    void schemaVacio() {
        String base = System.getenv("HC_PG_TEST_URL");
        admin = new JdbcTemplate(new DriverManagerDataSource(base));
        admin.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
        admin.execute("CREATE SCHEMA " + SCHEMA);
        ds = new DriverManagerDataSource(base + (base.contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA);
        jdbc = new JdbcTemplate(ds);
    }

    @AfterEach
    void borrarSchema() {
        if (admin != null) admin.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
    }

    private void v277Sintetico() {
        jdbc.execute("CREATE TABLE hot_click_pedido_tb (id_pedido BIGSERIAL PRIMARY KEY)");
        jdbc.execute("CREATE TABLE hot_click_ruta_entrega (id BIGSERIAL PRIMARY KEY)");
        jdbc.execute("INSERT INTO hot_click_pedido_tb (id_pedido) VALUES (1), (2)");
        jdbc.execute("INSERT INTO hot_click_ruta_entrega (id) VALUES (10)");
    }

    private Flyway flyway() {
        return Flyway.configure()
            .dataSource(ds)
            .schemas(SCHEMA)
            .defaultSchema(SCHEMA)
            .createSchemas(false)
            .locations("classpath:db/migration")
            .validateOnMigrate(true)
            .outOfOrder(false)
            .baselineOnMigrate(true)
            .baselineVersion("277")
            .baselineDescription("V277 sintetico cobro qr")
            .target(OBJETIVO)
            .load();
    }

    private void insertar(long pedido, String sesion, String estado) {
        jdbc.update("INSERT INTO hot_click_cobro_qr_parada (pedido_id, ruta_id, monto_crc, onvo_session_id, url, estado, "
            + "expira_en) VALUES (?, 10, 15000, ?, 'https://checkout.example/x', ?, NOW() + INTERVAL '15 minutes')",
            pedido, sesion, estado);
    }

    private List<String> indices() {
        return jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE schemaname = ? "
            + "AND tablename = 'hot_click_cobro_qr_parada' ORDER BY indexname", String.class, SCHEMA);
    }

    @Test
    @DisplayName("crea la tabla con el índice único parcial de QR abierto")
    void creaTabla() {
        v277Sintetico();

        MigrateResult r = flyway().migrate();

        assertThat(r.success).isTrue();
        assertThat(r.migrations.stream().map(m -> m.version).toList()).containsExactly("278");
        assertThat(indices()).contains("uq_cobro_qr_parada_abierto", "idx_cobro_qr_parada_estado",
            "idx_cobro_qr_parada_pedido", "uq_cobro_qr_parada_sesion");
        String def = jdbc.queryForObject("SELECT indexdef FROM pg_indexes WHERE schemaname = ? AND indexname = ?",
            String.class, SCHEMA, "uq_cobro_qr_parada_abierto");
        assertThat(def).contains("UNIQUE").contains("(pedido_id)").contains("WHERE").contains("CREADO");
    }

    @Test
    @DisplayName("un solo QR abierto por pedido; los cerrados no cuentan; sesión única; FK a pedido")
    void unoAbiertoPorPedido() {
        v277Sintetico();
        flyway().migrate();

        insertar(1, "cs_1", "CREADO");
        assertThatThrownBy(() -> insertar(1, "cs_2", "CREADO")).isInstanceOf(DuplicateKeyException.class);
        insertar(1, "cs_3", "CANCELADO");
        insertar(1, "cs_4", "PAGADO");
        insertar(2, "cs_5", "CREADO");
        assertThatThrownBy(() -> insertar(2, "cs_1", "EXPIRADO")).isInstanceOf(DuplicateKeyException.class);
        assertThatThrownBy(() -> insertar(99, "cs_6", "CREADO")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("idempotente: re-ejecutar el SQL no falla y un segundo migrate no aplica nada")
    void idempotente() throws IOException {
        v277Sintetico();
        flyway().migrate();
        insertar(1, "cs_1", "CREADO");

        String sql = new ClassPathResource("db/migration/V278__cobro_qr_parada.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(sql);

        var v = flyway().validateWithResult();
        assertThat(v.validationSuccessful).as("validate: %s", v.errorDetails).isTrue();
        assertThat(flyway().migrate().migrationsExecuted).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM hot_click_cobro_qr_parada", Integer.class)).isEqualTo(1);
    }
}
