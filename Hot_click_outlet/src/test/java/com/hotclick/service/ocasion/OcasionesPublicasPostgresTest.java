package com.hotclick.service.ocasion;

import com.hotclick.repository.OcasionNegocioFila;
import com.hotclick.repository.OcasionProductoFila;
import com.hotclick.repository.ProductoOcasionRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StreamUtils;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Postgres REAL (HC_PG_TEST_URL, el Postgres de servicio del job de CI; nunca QA ni producción): ejecuta de verdad
 * las dos consultas públicas de ocasiones y la migración V306 (dos veces: idempotente). Sin la variable el test NO
 * corre (queda SKIPPED, no es evidencia).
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
@Import(OcasionesPublicasPostgresTest.PgDataSource.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("Postgres: ocasiones públicas solo muestran lo comprable y con el precio que se cobra")
class OcasionesPublicasPostgresTest {

    private static final String SCHEMA = "hc_ocasiones_publicas";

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
    static void esquema() throws Exception {
        new JdbcTemplate(new DriverManagerDataSource(base())).execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
        new JdbcTemplate(new DriverManagerDataSource(base())).execute("CREATE SCHEMA " + SCHEMA);
        JdbcTemplate j = new JdbcTemplate(new DriverManagerDataSource(conSchema()));
        // Solo las columnas que leen las consultas; las demás tablas del producto no importan acá.
        j.execute("""
            CREATE TABLE hot_click_empresa_tb (
                id_empresa BIGINT PRIMARY KEY, slug VARCHAR(80), nombre_comercial VARCHAR(120), nombre_empresa VARCHAR(120),
                logo_url VARCHAR(255), categoria_negocio VARCHAR(80), estado_empresa VARCHAR(20) NOT NULL,
                visibilidad_publica BOOLEAN NOT NULL, es_prueba BOOLEAN NOT NULL, estado_plan VARCHAR(30),
                tienda_pausada BOOLEAN NOT NULL DEFAULT FALSE)
            """);
        j.execute("""
            CREATE TABLE hot_click_producto_tb (
                id_producto BIGINT PRIMARY KEY, fk_id_empresa BIGINT NOT NULL, fk_id_estado INTEGER NOT NULL,
                visible_catalogo BOOLEAN NOT NULL, vendido BOOLEAN NOT NULL, stock_actual INTEGER NOT NULL,
                titulo_producto VARCHAR(200), nombre_producto VARCHAR(200), precio_venta INTEGER NOT NULL,
                imagen_principal_url VARCHAR(255), en_oferta BOOLEAN NOT NULL DEFAULT FALSE, precio_oferta INTEGER,
                es_personalizado BOOLEAN NOT NULL DEFAULT FALSE, modo_precio_personalizado VARCHAR(20))
            """);
        String v306 = StreamUtils.copyToString(
            new org.springframework.core.io.ClassPathResource("db/migration/V306__ocasiones.sql").getInputStream(),
            StandardCharsets.UTF_8);
        j.execute(v306);
        j.execute(v306); // idempotente: segunda corrida sin error ni duplicados
        // Negocios: 1 válido; 2 sin aprobar; 3 oculto; 4 de prueba; 5 sin membresía; 6 pausado; 7 válido pero sin slug.
        j.update("INSERT INTO hot_click_empresa_tb VALUES "
            + "(1,'ok','Tienda OK','x','l.png','Café','ACTIVO',TRUE,FALSE,NULL,FALSE),"
            + "(2,'pend','Pend','x',NULL,NULL,'PENDIENTE',TRUE,FALSE,NULL,FALSE),"
            + "(3,'oculta','Oculta','x',NULL,NULL,'ACTIVO',FALSE,FALSE,NULL,FALSE),"
            + "(4,'prueba','Prueba','x',NULL,NULL,'ACTIVO',TRUE,TRUE,NULL,FALSE),"
            + "(5,'sinmem','Sin membresia','x',NULL,NULL,'ACTIVO',TRUE,FALSE,'REQUIERE_MEMBRESIA',FALSE),"
            + "(6,'pausada','Pausada','x',NULL,NULL,'ACTIVO',TRUE,FALSE,NULL,TRUE),"
            + "(7,NULL,'PRUEBA QA sin slug','x',NULL,NULL,'ACTIVO',TRUE,FALSE,NULL,FALSE)");
        // Productos del negocio válido: 1 normal, 2 en oferta, 3 a cotizar, y cuatro que NO deben salir.
        j.update("INSERT INTO hot_click_producto_tb (id_producto, fk_id_empresa, fk_id_estado, visible_catalogo, vendido, "
            + "stock_actual, nombre_producto, precio_venta, en_oferta, precio_oferta, es_personalizado, modo_precio_personalizado) VALUES "
            + "(1,1,1,TRUE,FALSE,5,'Normal',5000,FALSE,NULL,FALSE,NULL),"
            + "(2,1,1,TRUE,FALSE,5,'Oferta',10000,TRUE,8000,FALSE,NULL),"
            + "(3,1,1,TRUE,FALSE,5,'Cotizar',1,FALSE,NULL,TRUE,'COTIZACION'),"
            + "(4,1,1,FALSE,FALSE,5,'Oculto',100,FALSE,NULL,FALSE,NULL),"
            + "(5,1,1,TRUE,TRUE,5,'Vendido',100,FALSE,NULL,FALSE,NULL),"
            + "(6,1,1,TRUE,FALSE,0,'SinStock',100,FALSE,NULL,FALSE,NULL),"
            + "(7,1,2,TRUE,FALSE,5,'Inactivo',100,FALSE,NULL,FALSE,NULL),"
            + "(11,2,1,TRUE,FALSE,5,'DeNoAprobado',100,FALSE,NULL,FALSE,NULL),"
            + "(12,3,1,TRUE,FALSE,5,'DeOculto',100,FALSE,NULL,FALSE,NULL),"
            + "(13,4,1,TRUE,FALSE,5,'DePrueba',100,FALSE,NULL,FALSE,NULL),"
            + "(14,5,1,TRUE,FALSE,5,'SinMembresia',100,FALSE,NULL,FALSE,NULL),"
            + "(15,6,1,TRUE,FALSE,5,'DePausada',100,FALSE,NULL,FALSE,NULL),"
            + "(16,7,1,TRUE,FALSE,5,'DeSinSlug',100,FALSE,NULL,FALSE,NULL)");
        j.update("INSERT INTO hot_click_producto_ocasion_tb (fk_id_producto, fk_id_ocasion, origen) "
            + "SELECT p.id_producto, o.id_ocasion, 'MANUAL' FROM hot_click_producto_tb p, hot_click_ocasion_tb o "
            + "WHERE o.slug = 'regalar'");
    }

    @AfterAll
    static void borrarEsquema() {
        new JdbcTemplate(new DriverManagerDataSource(base())).execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
    }

    @Autowired ProductoOcasionRepository repo;

    private Long regalar() {
        return new JdbcTemplate(new DriverManagerDataSource(conSchema()))
            .queryForObject("SELECT id_ocasion FROM hot_click_ocasion_tb WHERE slug = 'regalar'", Long.class);
    }

    @Test
    @DisplayName("la migración V306 corre dos veces, deja 12 ocasiones y la marca de revisión en falso")
    void migracion() {
        JdbcTemplate j = new JdbcTemplate(new DriverManagerDataSource(conSchema()));
        assertThat(j.queryForObject("SELECT COUNT(*) FROM hot_click_ocasion_tb", Integer.class)).isEqualTo(12);
        assertThat(j.queryForObject("SELECT COUNT(*) FROM hot_click_producto_tb WHERE ocasiones_revisadas", Integer.class)).isZero();
    }

    @Test
    @DisplayName("/productos: solo los comprables, con el precio de oferta y los «a cotizar» sin precio")
    void productos() {
        var pagina = repo.productosPublicos(regalar(), PageRequest.of(0, 50));
        assertThat(pagina.getTotalElements()).isEqualTo(3);
        var porId = pagina.getContent().stream()
            .collect(java.util.stream.Collectors.toMap(OcasionProductoFila::getId, f -> f));
        assertThat(porId.keySet()).containsExactlyInAnyOrder(1L, 2L, 3L);
        assertThat(porId.get(1L).getPrecio()).isEqualTo(5000);
        assertThat(porId.get(1L).getPrecioAnterior()).isNull();
        assertThat(porId.get(2L).getPrecio()).isEqualTo(8000);
        assertThat(porId.get(2L).getPrecioAnterior()).isEqualTo(10000);
        assertThat(porId.get(3L).getCotizar()).isTrue();
        assertThat(porId.get(3L).getPrecio()).isNull();
        assertThat(porId.get(1L).getCotizar()).isFalse();
        assertThat(porId.get(1L).getNegocioSlug()).isEqualTo("ok");
    }

    @Test
    @DisplayName("/productos: ningún producto llega sin slug de negocio (el enlace a la tienda saldría roto)")
    void productosSinSlugQuedanFuera() {
        var pagina = repo.productosPublicos(regalar(), PageRequest.of(0, 50));
        assertThat(pagina.getContent()).extracting(OcasionProductoFila::getNegocioSlug).isNotEmpty().doesNotContainNull();
        assertThat(pagina.getContent()).extracting(OcasionProductoFila::getId).doesNotContain(16L);
    }

    @Test
    @DisplayName("/negocios: solo el negocio válido (no aprobado, oculto, de prueba, sin membresía, pausado ni sin slug)")
    void negocios() {
        var pagina = repo.negociosPublicos(regalar(), PageRequest.of(0, 50));
        assertThat(pagina.getTotalElements()).isEqualTo(1);
        OcasionNegocioFila f = pagina.getContent().get(0);
        assertThat(f.getSlug()).isEqualTo("ok");
        assertThat(f.getProductos()).isEqualTo(3);
    }

    @Test
    @DisplayName("una ocasión desactivada no aparece en las ocasiones del producto")
    void desactivadaNoSale() {
        JdbcTemplate j = new JdbcTemplate(new DriverManagerDataSource(conSchema()));
        assertThat(repo.slugsDeProducto(1L)).containsExactly("regalar");
        j.update("UPDATE hot_click_ocasion_tb SET activo = FALSE WHERE slug = 'regalar'");
        try {
            assertThat(repo.slugsDeProducto(1L)).isEmpty();
            assertThat(repo.activasDeProducto(1L)).isEmpty();
        } finally {
            j.update("UPDATE hot_click_ocasion_tb SET activo = TRUE WHERE slug = 'regalar'");
        }
    }
}
