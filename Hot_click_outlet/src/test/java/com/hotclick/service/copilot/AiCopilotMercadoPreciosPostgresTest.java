package com.hotclick.service.copilot;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Postgres REAL (HC_PG_TEST_URL, el Postgres de servicio del job de CI; nunca QA ni producción): comprueba que
 * la comparación de precios incluye filas con {@code es_personalizado} y {@code modo_precio_personalizado} en NULL
 * (nullable en V1__esquema_base_vacia.sql; NOT (NULL) las excluye sin COALESCE) y deja fuera los «a cotizar».
 * Sin la variable el test NO corre (queda SKIPPED, no es evidencia).
 */
@EnabledIfEnvironmentVariable(named = "HC_PG_TEST_URL", matches = ".+")
@DataJpaTest(properties = {
    "spring.flyway.enabled=false",
    "spring.sql.init.mode=never",
    "spring.jpa.hibernate.ddl-auto=none",
    "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect",
    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
    "spring.datasource.driver-class-name=org.postgresql.Driver"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("Postgres: la comparación de mercado no pierde productos por columnas de personalización en NULL")
class AiCopilotMercadoPreciosPostgresTest {

    private static final String SCHEMA = "hc_copilot_mercado";

    private static String base() { return System.getenv("HC_PG_TEST_URL"); }

    private static String conSchema() {
        return base() + (base().contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA;
    }

    @org.springframework.boot.test.context.TestConfiguration
    static class PgDataSource {
        @org.springframework.context.annotation.Bean
        DataSource dataSource() {
            com.zaxxer.hikari.HikariDataSource ds = new com.zaxxer.hikari.HikariDataSource();
            ds.setJdbcUrl(conSchema());
            ds.setMaximumPoolSize(2);
            return ds;
        }
    }

    @BeforeAll
    static void esquema() {
        new JdbcTemplate(new DriverManagerDataSource(base())).execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
        new JdbcTemplate(new DriverManagerDataSource(base())).execute("CREATE SCHEMA " + SCHEMA);
        JdbcTemplate j = new JdbcTemplate(new DriverManagerDataSource(conSchema()));
        // Solo las columnas que leen las consultas; es_personalizado y modo_precio_personalizado quedan
        // nullable a propósito, igual que en V1__esquema_base_vacia.sql.
        j.execute("""
            CREATE TABLE hot_click_empresa_tb (
                id_empresa BIGINT PRIMARY KEY, estado_empresa VARCHAR(20) NOT NULL,
                visibilidad_publica BOOLEAN NOT NULL, es_prueba BOOLEAN NOT NULL,
                estado_plan VARCHAR(30), tienda_pausada BOOLEAN NOT NULL DEFAULT FALSE)
            """);
        j.execute("""
            CREATE TABLE hot_click_categoria_tb (
                id_categoria BIGINT PRIMARY KEY, nombre_categoria VARCHAR(120))
            """);
        j.execute("""
            CREATE TABLE hot_click_producto_tb (
                id_producto BIGINT PRIMARY KEY, fk_id_empresa BIGINT, fk_id_categoria BIGINT,
                fk_id_estado INTEGER NOT NULL, visible_catalogo BOOLEAN NOT NULL, vendido BOOLEAN NOT NULL,
                stock_actual INTEGER NOT NULL, nombre_producto VARCHAR(200), precio_venta INTEGER NOT NULL,
                en_oferta BOOLEAN NOT NULL DEFAULT FALSE, precio_oferta INTEGER,
                es_personalizado BOOLEAN, modo_precio_personalizado VARCHAR(20))
            """);
        j.update("INSERT INTO hot_click_empresa_tb (id_empresa, estado_empresa, visibilidad_publica, es_prueba) "
            + "VALUES (1, 'ACTIVO', TRUE, FALSE)");
        j.update("INSERT INTO hot_click_categoria_tb VALUES (1, 'Herramientas')");
        // Negocio propio: 1 normal, 2 con es_personalizado NULL (el caso que NOT (NULL) se llevaba),
        // 3 «a cotizar» (no participa). Públicos: 10 normal y 11 con es_personalizado NULL.
        j.update("INSERT INTO hot_click_producto_tb (id_producto, fk_id_empresa, fk_id_categoria, fk_id_estado, "
            + "visible_catalogo, vendido, stock_actual, nombre_producto, precio_venta, en_oferta, precio_oferta, "
            + "es_personalizado, modo_precio_personalizado) VALUES "
            + "(1,1,1,1,TRUE,FALSE,5,'Mesa plegable',5000,FALSE,NULL,NULL,NULL),"
            + "(2,1,1,1,TRUE,FALSE,5,'Silla plegable',3000,FALSE,NULL,NULL,NULL),"
            + "(3,1,1,1,TRUE,FALSE,5,'Trono a cotizar',1,FALSE,NULL,TRUE,'COTIZACION'),"
            + "(10,NULL,1,1,TRUE,FALSE,5,'Banco publico',4000,FALSE,NULL,NULL,NULL),"
            + "(11,NULL,1,1,TRUE,FALSE,5,'Taburete publico',6000,FALSE,NULL,NULL,NULL)");
    }

    @AfterAll
    static void borrarEsquema() {
        new JdbcTemplate(new DriverManagerDataSource(base())).execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
    }

    @Autowired JdbcTemplate jdbc;

    @Test
    @DisplayName("propios y públicos con es_personalizado NULL salen; el «a cotizar» con ₡1 no")
    void nullPersonalizadoParticipa() {
        AiCopilotMercadoQueries queries = new AiCopilotMercadoQueries();
        ReflectionTestUtils.setField(queries, "jdbc", jdbc);

        String salida = queries.compararCatalogoPublico(1L);

        assertThat(salida).contains("Mesa plegable (₡5.000)").contains("Silla plegable (₡3.000)");
        assertThat(salida).doesNotContain("Trono a cotizar");
        // Públicos de Herramientas: 4.000 y 6.000 (el NULL de la fila 11 no la excluye) → percentiles definidos.
        assertThat(salida).contains("Estás cerca del típico de Herramientas")   // Mesa 5.000 entre 4.000 y 6.000
            .contains("Estás más barato que el típico de Herramientas");        // Silla 3.000 debajo de ambos
    }
}
