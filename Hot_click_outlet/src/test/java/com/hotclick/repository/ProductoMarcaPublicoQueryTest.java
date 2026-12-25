package com.hotclick.repository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("findByMarcaPublico: mismo gate de visibilidad que el catálogo público")
class ProductoMarcaPublicoQueryTest {

    private static Query consulta(String metodo) throws Exception {
        return ProductoRepository.class.getMethod(metodo, Long.class, Integer.class, org.springframework.data.domain.Pageable.class)
            .getAnnotation(Query.class);
    }

    @Test
    void lleganLasMismasCondicionesDeVisibilidadQueElCatalogo() throws Exception {
        Query q = consulta("findByMarcaPublico");
        for (String sql : new String[] {q.value(), q.countQuery()}) {
            assertThat(sql)
                .contains("p.fk_id_estado = :estado", "p.stock_actual > 0", "p.visible_catalogo = TRUE", "p.vendido = FALSE",
                    "e.estado_empresa = 'ACTIVO'", "e.visibilidad_publica = TRUE", "e.es_prueba = FALSE",
                    "e.estado_plan <> 'REQUIERE_MEMBRESIA'", "e.tienda_pausada = FALSE");
        }
        assertThat(q.value()).contains("ORDER BY p.fecha_creacion DESC NULLS LAST, p.id_producto DESC");
    }

    // Postgres: se omite sin HC_PG_TEST_URL. Hoy NINGÚN paso de .github/workflows/ci.yml la lista en -Dtest,
    // así que no corre en CI; se ejecuta a mano con HC_PG_TEST_URL apuntando a un Postgres local desechable.
    @EnabledIfEnvironmentVariable(named = "HC_PG_TEST_URL", matches = ".+")
    @Test
    void postgresOcultaLoNoPublicoYPaginaSinRepetir() throws Exception {
        String schema = "hc_marca_publico";
        String base = System.getenv("HC_PG_TEST_URL");
        JdbcTemplate admin = new JdbcTemplate(new DriverManagerDataSource(base));
        try {
            admin.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
            admin.execute("CREATE SCHEMA " + schema);
            JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
                base + (base.contains("?") ? "&" : "?") + "currentSchema=" + schema));
            jdbc.execute("""
                CREATE TABLE hot_click_empresa_tb (
                    id_empresa BIGSERIAL PRIMARY KEY, estado_empresa VARCHAR(30) NOT NULL,
                    visibilidad_publica BOOLEAN NOT NULL, estado_plan VARCHAR(20),
                    es_prueba BOOLEAN NOT NULL DEFAULT FALSE, tienda_pausada BOOLEAN NOT NULL DEFAULT FALSE)
                """);
            jdbc.execute("""
                CREATE TABLE hot_click_producto_tb (
                    id_producto BIGSERIAL PRIMARY KEY, nombre_producto VARCHAR(160) NOT NULL,
                    fk_id_estado INT NOT NULL, visible_catalogo BOOLEAN NOT NULL, vendido BOOLEAN NOT NULL,
                    stock_actual INT NOT NULL, fk_id_marca BIGINT, fecha_creacion TIMESTAMP,
                    fk_id_empresa BIGINT NOT NULL)
                """);
            long ok = empresa(jdbc, "ACTIVO", true, "ACTIVO", false, false);
            long pausada = empresa(jdbc, "ACTIVO", true, "ACTIVO", false, true);
            long prueba = empresa(jdbc, "ACTIVO", true, "ACTIVO", true, false);
            long sinPlan = empresa(jdbc, "ACTIVO", true, "REQUIERE_MEMBRESIA", false, false);
            // Mismo timestamp en todos: el desempate por id debe dar un orden estable.
            for (int i = 1; i <= 5; i++) producto(jdbc, "visible-" + i, ok, true, false);
            producto(jdbc, "oculto", ok, false, false);
            producto(jdbc, "vendido", ok, true, true);
            producto(jdbc, "pausada", pausada, true, false);
            producto(jdbc, "prueba", prueba, true, false);
            producto(jdbc, "sin-plan", sinPlan, true, false);
            sinStock(jdbc, "sin-stock", ok);

            // Mismo SQL del @Query, pero seleccionando solo el id (el original trae p.*).
            String sql = consulta("findByMarcaPublico").value().replace("SELECT p.*", "SELECT p.id_producto");
            NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
            List<Long> todos = new ArrayList<>();
            for (int pagina = 0; pagina < 3; pagina++) {
                todos.addAll(named.queryForList(sql + " LIMIT 2 OFFSET " + (pagina * 2),
                    new MapSqlParameterSource("marcaId", 9L).addValue("estado", 1), Long.class));
            }
            List<Long> ids = jdbc.queryForList(
                "SELECT id_producto FROM hot_click_producto_tb WHERE nombre_producto LIKE 'visible-%' ORDER BY id_producto DESC", Long.class);
            assertThat(todos).containsExactlyElementsOf(ids);
        } finally {
            admin.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    private static long empresa(JdbcTemplate j, String estado, boolean visible, String plan, boolean prueba, boolean pausada) {
        return j.queryForObject("INSERT INTO hot_click_empresa_tb (estado_empresa, visibilidad_publica, estado_plan, es_prueba, tienda_pausada) "
            + "VALUES (?,?,?,?,?) RETURNING id_empresa", Long.class, estado, visible, plan, prueba, pausada);
    }

    private static void sinStock(JdbcTemplate j, String nombre, long empresa) {
        j.update("INSERT INTO hot_click_producto_tb (nombre_producto, fk_id_estado, visible_catalogo, vendido, stock_actual, fk_id_marca, fecha_creacion, fk_id_empresa) "
            + "VALUES (?,?,?,?,?,?,?,?)", nombre, 1, true, false, 0, 9L, java.sql.Timestamp.valueOf("2026-01-01 10:00:00"), empresa);
    }

    private static void producto(JdbcTemplate j, String nombre, long empresa, boolean visible, boolean vendido) {
        j.update("INSERT INTO hot_click_producto_tb (nombre_producto, fk_id_estado, visible_catalogo, vendido, stock_actual, fk_id_marca, fecha_creacion, fk_id_empresa) "
            + "VALUES (?,?,?,?,?,?,?,?)", nombre, 1, visible, vendido, 5, 9L, java.sql.Timestamp.valueOf("2026-01-01 10:00:00"), empresa);
    }
}
