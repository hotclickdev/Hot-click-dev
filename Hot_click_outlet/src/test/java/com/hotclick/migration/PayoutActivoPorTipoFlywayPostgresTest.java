package com.hotclick.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * S-047 (V277) sobre PostgreSQL real: un payout activo por empresa Y por tipo de liquidación.
 *
 * <p>Schema propio {@value #SCHEMA}, recreado en cada test. Se crea a mano el estado mínimo de
 * {@code hot_click_payout_request_tb} al que llega V277 (V276 sintético: columnas de V80 + V169 y el índice
 * {@code uq_payout_activo_por_empresa} de V81, con filas previas) y Flyway baselinea en 276 con la misma
 * configuración que la app. V277 se aplica desde el archivo real del classpath.
 */
@EnabledIfEnvironmentVariable(named = "HC_PG_TEST_URL", matches = ".+")
@DisplayName("PostgreSQL: V277 un payout activo por empresa y por tipo (S-047)")
class PayoutActivoPorTipoFlywayPostgresTest {

    static final String SCHEMA = "hc_payout_tipo_flyway";
    private static final String OBJETIVO = "277";
    private static final String DIA_CORTE = "TIMESTAMP '2027-07-16 06:30:00'";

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

    /** Tabla de payouts como queda tras V81 + V169, con el índice viejo y tres filas previas. */
    private void v276Sintetico() {
        jdbc.execute("""
            CREATE TABLE hot_click_payout_request_tb (
                id_payout        BIGSERIAL PRIMARY KEY,
                fk_id_empresa    BIGINT      NOT NULL,
                monto            BIGINT      NOT NULL,
                estado           VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE',
                tipo_liquidacion VARCHAR(15) NOT NULL DEFAULT 'MANUAL',
                fecha_solicitud  TIMESTAMP   NOT NULL DEFAULT NOW())
            """);
        jdbc.execute("""
            CREATE UNIQUE INDEX uq_payout_activo_por_empresa
                ON hot_click_payout_request_tb (fk_id_empresa)
                WHERE estado IN ('PENDIENTE', 'EN_PROCESO')
            """);
        insertar(1, 5_000, "PAGADO", "TARJETA");
        insertar(1, 7_000, "PENDIENTE", "MANUAL");
        insertar(2, 9_000, "EN_PROCESO", "CONTRA_ENTREGA");
    }

    private void insertar(long empresa, long monto, String estado, String tipo) {
        jdbc.update("INSERT INTO hot_click_payout_request_tb (fk_id_empresa, monto, estado, tipo_liquidacion, fecha_solicitud) "
            + "VALUES (?, ?, ?, ?, " + DIA_CORTE + ")", empresa, monto, estado, tipo);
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
            .baselineVersion("276")
            .baselineDescription("V276 sintetico payout por tipo")
            .target(OBJETIVO)
            .load();
    }

    private List<Map<String, Object>> filas() {
        return jdbc.queryForList("SELECT id_payout, fk_id_empresa, monto, estado, tipo_liquidacion, fecha_solicitud "
            + "FROM hot_click_payout_request_tb ORDER BY id_payout");
    }

    private List<String> indicesUnicos() {
        return jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE schemaname = ? "
            + "AND tablename = 'hot_click_payout_request_tb' AND indexdef LIKE 'CREATE UNIQUE INDEX uq_%'", String.class, SCHEMA);
    }

    @Test
    @DisplayName("migraSinTocarFilasYCambiaElIndice")
    void migraSinTocarFilasYCambiaElIndice() {
        v276Sintetico();
        var antes = filas();

        MigrateResult r = flyway().migrate();

        assertThat(r.success).isTrue();
        assertThat(r.migrations.stream().map(m -> m.version).toList()).containsExactly("277");
        assertThat(filas()).isEqualTo(antes);
        assertThat(indicesUnicos()).containsExactly("uq_payout_activo_por_empresa_tipo");
        String def = jdbc.queryForObject("SELECT indexdef FROM pg_indexes WHERE schemaname = ? AND indexname = ?",
            String.class, SCHEMA, "uq_payout_activo_por_empresa_tipo");
        assertThat(def).contains("(fk_id_empresa, tipo_liquidacion)").contains("WHERE")
            .contains("PENDIENTE").contains("EN_PROCESO");
    }

    @Test
    @DisplayName("contraEntregaYTarjetaElMismoCorteGeneranDosPayouts")
    void contraEntregaYTarjetaElMismoCorteGeneranDosPayouts() {
        v276Sintetico();
        // Antes de V277: con un payout abierto de la empresa 1, la liquidación del corte choca contra el índice viejo.
        assertThatThrownBy(() -> insertar(1, 5_739, "PENDIENTE", "CONTRA_ENTREGA"))
            .isInstanceOf(DuplicateKeyException.class);

        flyway().migrate();

        insertar(1, 5_739, "PENDIENTE", "CONTRA_ENTREGA");
        insertar(1, 1_739, "PENDIENTE", "TARJETA");
        Integer abiertosDelCorte = jdbc.queryForObject("SELECT COUNT(*) FROM hot_click_payout_request_tb "
            + "WHERE fk_id_empresa = 1 AND estado IN ('PENDIENTE', 'EN_PROCESO') AND tipo_liquidacion <> 'MANUAL' "
            + "AND fecha_solicitud = " + DIA_CORTE, Integer.class);
        assertThat(abiertosDelCorte).isEqualTo(2);

        // La garantía de V81 sigue por tipo: un segundo payout abierto del mismo tipo no entra.
        assertThatThrownBy(() -> insertar(1, 100, "PENDIENTE", "TARJETA")).isInstanceOf(DuplicateKeyException.class);
        assertThatThrownBy(() -> insertar(1, 100, "EN_PROCESO", "CONTRA_ENTREGA")).isInstanceOf(DuplicateKeyException.class);
        assertThatThrownBy(() -> insertar(1, 100, "PENDIENTE", "MANUAL")).isInstanceOf(DuplicateKeyException.class);
        // Los cerrados no cuentan.
        insertar(1, 100, "PAGADO", "TARJETA");
        insertar(1, 100, "RECHAZADO", "TARJETA");
    }

    @Test
    @DisplayName("idempotenteYSegundoMigrateSinReaplicar")
    void idempotenteYSegundoMigrateSinReaplicar() throws IOException {
        v276Sintetico();
        flyway().migrate();
        var antes = filas();

        String sql = new ClassPathResource("db/migration/V277__payout_activo_por_tipo.sql")
            .getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(sql);

        var v = flyway().validateWithResult();
        assertThat(v.validationSuccessful).as("validate: %s", v.errorDetails).isTrue();
        assertThat(flyway().migrate().migrationsExecuted).isZero();
        assertThat(filas()).isEqualTo(antes);
        assertThat(indicesUnicos()).containsExactly("uq_payout_activo_por_empresa_tipo");
    }
}
