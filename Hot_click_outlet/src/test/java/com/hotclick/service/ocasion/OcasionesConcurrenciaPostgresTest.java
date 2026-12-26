package com.hotclick.service.ocasion;

import com.hotclick.dto.OcasionAdminRequest;
import com.hotclick.repository.ProductoOcasionRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Concurrencia REAL de ocasiones (deuda B8 de la revisión del PR #945) contra PostgreSQL REAL
 * (HC_PG_TEST_URL; base local desechable, nunca QA ni producción). Ejecuta {@link OcasionService} con sus
 * repositorios de verdad y varios hilos, cada uno con su propia transacción: el bloqueo de fila
 * {@code findByIdForUpdate} (SELECT ... FOR UPDATE) es lo que se pone a prueba, así que con H2 no sirve.
 * El esquema sale de las entidades (ddl create en un schema propio) y se borra al terminar. Sin la variable
 * queda SKIPPED (no es evidencia).
 */
@EnabledIfEnvironmentVariable(named = "HC_PG_TEST_URL", matches = ".+")
@DataJpaTest(properties = {
    "spring.flyway.enabled=false",
    "spring.sql.init.mode=never",
    "spring.jpa.hibernate.ddl-auto=create",
    "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect",
    "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect",
    "spring.datasource.driver-class-name=org.postgresql.Driver"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OcasionService.class, OcasionesConcurrenciaPostgresTest.PgDataSource.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("Postgres: ocasiones bajo concurrencia (tope de 3, no pisar lo manual, idempotencia, alta duplicada)")
class OcasionesConcurrenciaPostgresTest {

    private static final String SCHEMA = "hc_ocasiones_conc";
    private static final int HILOS = 12;
    private static final long PRODUCTO = 100L;
    private static final List<String> SLUGS = List.of("regalar", "celebrar", "antojo", "para-mama", "para-papa", "con-amor");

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
            ds.setMaximumPoolSize(HILOS + 2);
            return ds;
        }
    }

    @BeforeAll
    static void esquema() {
        JdbcTemplate admin = new JdbcTemplate(new DriverManagerDataSource(base()));
        admin.execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
        admin.execute("CREATE SCHEMA " + SCHEMA);
    }

    @AfterAll
    static void borrarEsquema() {
        new JdbcTemplate(new DriverManagerDataSource(base())).execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
    }

    @Autowired OcasionService servicio;
    @Autowired ProductoOcasionRepository relaciones;
    @Autowired DataSource ds;

    private JdbcTemplate jdbc() { return new JdbcTemplate(ds); }

    @BeforeEach
    void datos() {
        JdbcTemplate j = jdbc();
        j.execute("DELETE FROM hot_click_producto_ocasion_tb");
        j.execute("DELETE FROM hot_click_producto_tb");
        j.execute("DELETE FROM hot_click_ocasion_tb");
        // Las llaves foráneas de bodega, categoría y usuario no importan acá (datos mínimos de PRUEBA QA).
        for (String c : List.of("fk_id_bodega", "fk_id_categoria", "fk_id_admin_cliente")) {
            j.execute("ALTER TABLE hot_click_producto_tb ALTER COLUMN " + c + " DROP NOT NULL");
        }
        int orden = 1;
        for (String s : SLUGS) {
            j.update("INSERT INTO hot_click_ocasion_tb (slug, nombre_es, nombre_en, nombre_pt, orden, activo) VALUES (?,?,?,?,?,TRUE)",
                s, s, s, s, orden++);
        }
        insertarProducto(PRODUCTO);
        insertarProducto(PRODUCTO + 1);
    }

    /** Fila mínima de PRUEBA QA: rellena toda columna NOT NULL sin valor por defecto según su tipo. */
    private void insertarProducto(long id) {
        JdbcTemplate j = jdbc();
        List<Map<String, Object>> cols = j.queryForList(
            "SELECT column_name, data_type FROM information_schema.columns WHERE table_schema = ? "
                + "AND table_name = 'hot_click_producto_tb' AND is_nullable = 'NO' AND column_default IS NULL "
                + "AND is_identity = 'NO' AND column_name <> 'id_producto'", SCHEMA);
        List<String> nombres = new ArrayList<>(List.of("id_producto"));
        List<Object> valores = new ArrayList<>(List.of(id));
        for (Map<String, Object> c : cols) {
            nombres.add((String) c.get("column_name"));
            String t = (String) c.get("data_type");
            valores.add(switch (t) {
                case "boolean" -> Boolean.FALSE;
                case "integer", "bigint", "smallint", "numeric", "double precision", "real" -> 1;
                case "timestamp without time zone", "timestamp with time zone" -> new java.sql.Timestamp(System.currentTimeMillis());
                case "date" -> new java.sql.Date(System.currentTimeMillis());
                default -> "PRUEBA QA";
            });
        }
        j.update("INSERT INTO hot_click_producto_tb (" + String.join(",", nombres) + ") VALUES ("
            + "?,".repeat(nombres.size() - 1) + "?)", valores.toArray());
    }

    /** Corre las tareas a la vez (misma barrera) y devuelve las excepciones (null = sin error), en orden. */
    private static List<Throwable> enParalelo(List<Callable<Object>> tareas) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tareas.size());
        try {
            CountDownLatch listos = new CountDownLatch(tareas.size());
            CountDownLatch salida = new CountDownLatch(1);
            List<Future<Throwable>> fs = new ArrayList<>();
            for (Callable<Object> t : tareas) {
                fs.add(pool.submit(() -> {
                    listos.countDown();
                    salida.await(15, TimeUnit.SECONDS);
                    try { t.call(); return null; } catch (Throwable e) { return e; }
                }));
            }
            assertThat(listos.await(15, TimeUnit.SECONDS)).isTrue();
            salida.countDown();
            List<Throwable> res = new ArrayList<>();
            for (Future<Throwable> f : fs) res.add(f.get(60, TimeUnit.SECONDS));
            return res;
        } finally {
            pool.shutdownNow();
        }
    }

    private int filas(long producto) {
        return jdbc().queryForObject("SELECT COUNT(*) FROM hot_click_producto_ocasion_tb WHERE fk_id_producto = ?",
            Integer.class, producto);
    }

    private boolean revisado(long producto) {
        return Boolean.TRUE.equals(jdbc().queryForObject(
            "SELECT ocasiones_revisadas FROM hot_click_producto_tb WHERE id_producto = ?", Boolean.class, producto));
    }

    @Test
    @DisplayName("la IA propone ocasiones distintas desde 12 hilos: nunca más de 3 en la fila, sin errores")
    void iaTopeDeTresBajoCarrera() throws Exception {
        List<Callable<Object>> tareas = new ArrayList<>();
        for (int i = 0; i < HILOS; i++) {
            String a = SLUGS.get(i % SLUGS.size()), b = SLUGS.get((i + 1) % SLUGS.size());
            tareas.add(() -> servicio.asignarOcasionesIa(PRODUCTO, List.of(a, b)));
        }
        assertThat(enParalelo(tareas)).containsOnlyNulls();
        assertThat(filas(PRODUCTO)).isEqualTo(OcasionService.MAX_POR_PRODUCTO);
        assertThat(jdbc().queryForObject("SELECT COUNT(*) FROM hot_click_producto_ocasion_tb WHERE origen <> 'IA'", Integer.class)).isZero();
    }

    @Test
    @DisplayName("la IA repite la misma propuesta 12 veces a la vez: idempotente, una sola fila por ocasión")
    void iaIdempotenteBajoCarrera() throws Exception {
        List<Callable<Object>> tareas = new ArrayList<>();
        for (int i = 0; i < HILOS; i++) tareas.add(() -> servicio.asignarOcasionesIa(PRODUCTO, List.of("regalar", "antojo")));
        assertThat(enParalelo(tareas)).containsOnlyNulls();
        assertThat(relaciones.slugsDeProducto(PRODUCTO)).containsExactlyInAnyOrder("regalar", "antojo");
        assertThat(filas(PRODUCTO)).isEqualTo(2);
        // Una vez más, ya en reposo: no cambia nada.
        assertThat(servicio.asignarOcasionesIa(PRODUCTO, List.of("regalar", "antojo"))).containsExactlyInAnyOrder("regalar", "antojo");
        assertThat(filas(PRODUCTO)).isEqualTo(2);
    }

    @Test
    @DisplayName("el administrador fija conjuntos distintos a la vez: gana uno completo (no una mezcla), sin errores de llave")
    void adminFijarBajoCarrera() throws Exception {
        List<List<String>> conjuntos = List.of(
            List.of("regalar", "celebrar", "antojo"), List.of("para-mama", "para-papa", "con-amor"),
            List.of("regalar", "con-amor"), List.of("celebrar"));
        List<Callable<Object>> tareas = new ArrayList<>();
        for (int i = 0; i < HILOS; i++) {
            List<String> c = conjuntos.get(i % conjuntos.size());
            tareas.add(() -> servicio.fijarComoAdmin(PRODUCTO, c));
        }
        assertThat(enParalelo(tareas)).containsOnlyNulls();
        List<String> finales = relaciones.slugsDeProducto(PRODUCTO);
        assertThat(finales.size()).isLessThanOrEqualTo(OcasionService.MAX_POR_PRODUCTO);
        assertThat(conjuntos.stream().anyMatch(c -> c.size() == finales.size() && finales.containsAll(c))).as("conjunto %s", finales).isTrue();
        assertThat(revisado(PRODUCTO)).isTrue();
    }

    @Test
    @DisplayName("admin y IA a la vez: la decisión del administrador siempre prevalece (sin etiquetas IA ni más de 3)")
    void adminContraIa() throws Exception {
        for (int ronda = 0; ronda < 5; ronda++) {
            jdbc().update("DELETE FROM hot_click_producto_ocasion_tb");
            jdbc().update("UPDATE hot_click_producto_tb SET ocasiones_revisadas = FALSE");
            List<Callable<Object>> tareas = new ArrayList<>();
            for (int i = 0; i < HILOS; i++) {
                if (i % 2 == 0) tareas.add(() -> servicio.asignarOcasionesIa(PRODUCTO, List.of("celebrar", "antojo", "para-papa")));
                else tareas.add(() -> servicio.fijarComoAdmin(PRODUCTO, List.of("regalar")));
            }
            assertThat(enParalelo(tareas)).containsOnlyNulls();
            assertThat(relaciones.slugsDeProducto(PRODUCTO)).containsExactly("regalar");
            assertThat(revisado(PRODUCTO)).isTrue();
            assertThat(jdbc().queryForObject("SELECT COUNT(*) FROM hot_click_producto_ocasion_tb WHERE origen = 'IA'", Integer.class)).isZero();
        }
    }

    @Test
    @DisplayName("el administrador deja la lista vacía y la IA llega después (o a la vez): no agrega nada")
    void listaVaciaDelAdminBloqueaIa() throws Exception {
        servicio.fijarComoAdmin(PRODUCTO, List.of());
        List<Callable<Object>> tareas = new ArrayList<>();
        for (int i = 0; i < HILOS; i++) tareas.add(() -> servicio.asignarOcasionesIa(PRODUCTO, List.of("regalar")));
        assertThat(enParalelo(tareas)).containsOnlyNulls();
        assertThat(filas(PRODUCTO)).isZero();
    }

    @Test
    @DisplayName("un producto bloqueado no frena a otro: dos productos distintos avanzan sin cruzarse")
    void productosDistintosNoSeCruzan() throws Exception {
        List<Callable<Object>> tareas = new ArrayList<>();
        for (int i = 0; i < HILOS; i++) {
            long p = PRODUCTO + (i % 2);
            tareas.add(() -> servicio.asignarOcasionesIa(p, List.of("regalar", "celebrar", "antojo", "para-mama")));
        }
        assertThat(enParalelo(tareas)).containsOnlyNulls();
        assertThat(filas(PRODUCTO)).isEqualTo(3);
        assertThat(filas(PRODUCTO + 1)).isEqualTo(3);
    }

    @Test
    @DisplayName("alta del mismo slug desde 12 hilos: exactamente una gana, el resto recibe OcasionDuplicadaException (409)")
    void altaDuplicadaBajoCarrera() throws Exception {
        OcasionAdminRequest r = new OcasionAdminRequest("nueva-ocasion", "Nueva", "New", "Nova", "gift", 50, true);
        List<Callable<Object>> tareas = new ArrayList<>();
        for (int i = 0; i < HILOS; i++) tareas.add(() -> servicio.crear(r));
        List<Throwable> res = enParalelo(tareas);
        AtomicInteger ok = new AtomicInteger(), dup = new AtomicInteger();
        List<Throwable> otros = new ArrayList<>();
        for (Throwable t : res) {
            if (t == null) ok.incrementAndGet();
            else if (t instanceof OcasionService.OcasionDuplicadaException) dup.incrementAndGet();
            else otros.add(t);
        }
        assertThat(otros).as("errores inesperados (deberían ser 409)").isEmpty();
        assertThat(ok.get()).isEqualTo(1);
        assertThat(dup.get()).isEqualTo(HILOS - 1);
        assertThat(jdbc().queryForObject("SELECT COUNT(*) FROM hot_click_ocasion_tb WHERE slug = 'nueva-ocasion'", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("ocasión desactivada a mitad de la carrera: no ocupa cupo ni se cuenta (la IA llena con activas)")
    void desactivadaNoOcupaCupo() throws Exception {
        servicio.asignarOcasionesIa(PRODUCTO, List.of("regalar", "celebrar", "antojo"));
        jdbc().update("UPDATE hot_click_ocasion_tb SET activo = FALSE WHERE slug = 'regalar'");
        List<Callable<Object>> tareas = new ArrayList<>();
        for (int i = 0; i < HILOS; i++) tareas.add(() -> servicio.asignarOcasionesIa(PRODUCTO, List.of("para-mama", "para-papa")));
        assertThat(enParalelo(tareas)).containsOnlyNulls();
        assertThat(relaciones.slugsDeProducto(PRODUCTO)).hasSize(3).doesNotContain("regalar");
    }
}
